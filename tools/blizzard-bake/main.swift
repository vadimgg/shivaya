// Bakes the Android snow switch with the app's two artwork renderers and the original alpha movie.
// Build and run with make blizzard-baked from the repository root.
import Foundation
import Metal

private let width = 720, height = 1280, fps = 30
// Keep the 554×1206 source at its original aspect. Extend its edges for wider portraits.
private let snowWidth = 588
private let border = (width - snowWidth) / 2
private let bytesPerFrame = width * height * 4
private let root = URL(fileURLWithPath: FileManager.default.currentDirectoryPath)
private let shared = root.appendingPathComponent("shared/chant-assets")
private let tools = root.appendingPathComponent("build/tools")
private let output = shared.appendingPathComponent("kailash-blizzard-baked.mp4")
private let staging = shared.appendingPathComponent(".blizzard-\(UUID().uuidString).mp4")

private enum BakeError: Error {
    case renderer, gpuFrame, truncatedFrame, movieDecode, movieEncode
}

private func render(_ command: MTLCommandBuffer, from texture: MTLTexture, into pixels: inout [UInt8]) throws {
    command.commit()
    command.waitUntilCompleted()
    guard command.status == .completed else { throw command.error ?? BakeError.gpuFrame }
    pixels.withUnsafeMutableBytes {
        texture.getBytes($0.baseAddress!, bytesPerRow: width * 4,
                         from: MTLRegionMake2D(0, 0, width, height), mipmapLevel: 0)
    }
}

private func frame(from pipe: FileHandle) throws -> Data? {
    var bytes = Data()
    bytes.reserveCapacity(bytesPerFrame)
    while bytes.count < bytesPerFrame {
        guard let part = try pipe.read(upToCount: bytesPerFrame - bytes.count), !part.isEmpty else {
            if bytes.isEmpty { return nil }
            throw BakeError.truncatedFrame
        }
        bytes.append(part)
    }
    return bytes
}

private func bake() throws {
    AumTuning.url = shared.appendingPathComponent("aum.json")
    KailashTuning.url = shared.appendingPathComponent("kailash.json")
    Fonts.register { root.appendingPathComponent("shared/fonts/\($0).ttf") }
    guard let device = MTLCreateSystemDefaultDevice() else { throw BakeError.renderer }
    let kindleLibrary = try device.makeLibrary(URL: tools.appendingPathComponent("sky.metallib"))
    let kailashLibrary = try device.makeLibrary(URL: tools.appendingPathComponent("meditation.metallib"))
    let resource: (String, String) -> URL? = { name, ext in shared.appendingPathComponent("\(name).\(ext)") }
    guard let kindle = KindleRenderer(device: device, library: kindleLibrary, resource: resource),
          let kailash = KailashRenderer(device: device, library: kailashLibrary, resource: resource)
    else { throw BakeError.renderer }

    let descriptor = MTLTextureDescriptor.texture2DDescriptor(
        pixelFormat: .bgra8Unorm, width: width, height: height, mipmapped: false,
    )
    descriptor.usage = .renderTarget
    descriptor.storageMode = .shared
    guard let target = device.makeTexture(descriptor: descriptor),
          let first = kailash.queue.makeCommandBuffer() else { throw BakeError.gpuFrame }
    var mountain = [UInt8](repeating: 0, count: bytesPerFrame)
    var rim = mountain
    var picture = mountain
    try kailash.draw(first, into: target, clock: 0, light: .startScreen, bottomShade: 0.5)
    try render(first, from: target, into: &mountain)

    let pass = MTLRenderPassDescriptor()
    pass.colorAttachments[0].texture = target
    pass.colorAttachments[0].loadAction = .clear
    pass.colorAttachments[0].storeAction = .store
    pass.colorAttachments[0].clearColor = MTLClearColor(red: 0, green: 0, blue: 0, alpha: 1)

    let decode = previewFFmpeg([
        "-v", "error", "-i", shared.appendingPathComponent("kailash-blizzard.mov").path,
        "-vf", "fps=\(fps),format=gbrap,scale=\(snowWidth):\(height)," +
            "pad=\(width):\(height):\(border):0:color=black@0,fillborders=left=\(border):right=\(border):mode=mirror,format=bgra",
        "-f", "rawvideo", "-pix_fmt", "bgra", "-",
    ])
    let snow = Pipe()
    decode.standardOutput = snow
    try decode.run()
    defer { if decode.isRunning { decode.terminate() }; decode.waitUntilExit() }

    let encode = previewFFmpeg([
        "-v", "error", "-y", "-f", "rawvideo", "-pix_fmt", "bgra", "-s", "\(width)x\(height)",
        "-r", "\(fps)", "-i", "-", "-an", "-vf", "scale=out_color_matrix=bt709:out_range=tv",
        "-c:v", "libx264", "-profile:v", "high", "-preset", "slow", "-crf", "17", "-pix_fmt", "yuv420p",
        "-color_primaries", "bt709", "-color_trc", "bt709", "-colorspace", "bt709", "-color_range", "tv",
        "-movflags", "+faststart", staging.path,
    ])
    let stream = Pipe()
    encode.standardInput = stream
    signal(SIGPIPE, SIG_IGN)
    try encode.run()
    defer {
        try? stream.fileHandleForWriting.close()
        encode.waitUntilExit()
        try? FileManager.default.removeItem(at: staging)
    }

    // The feather follows blizzardFragment.frag. Cache the spatial terms for the whole clip.
    let coordinates = (0..<(width * height)).map { i in
        let x = (Double(i % width) + 0.5) / Double(width)
        let y = 1 - (Double(i / width) + 0.5) / Double(height)
        return (along: 0.48 * x + 0.52 * y, bend: 0.13 * (x - y) * (x - y))
    }
    var index = 0
    while let flakes = try frame(from: snow.fileHandleForReading) {
        let t = Double(index) / Double(fps)
        let reveal = smoothstep(1.48, 1.86, t) // Android's snowBackdropReveal.
        if reveal > 0 {
            guard let command = kindle.queue.makeCommandBuffer(),
                  let encoder = command.makeRenderCommandEncoder(descriptor: pass)
            else { throw BakeError.gpuFrame }
            kindle.encode(encoder, .resting(since: t + 0.12, drops: false), w: Double(width), h: Double(height),
                          baseY: Stage.kindleY, titleY: Stage.sessionWordY)
            encoder.endEncoding()
            try render(command, from: target, into: &rim)
        }
        let entrance = smoothstep(0, 0.60, t)
        let departure = smoothstep(2.40, 3.20, t)
        let front = -0.06 + 1.38 * entrance
        let tail = -0.33 + 1.35 * departure
        flakes.withUnsafeBytes { raw in
            let snow = raw.bindMemory(to: UInt8.self)
            for i in coordinates.indices {
                let pixel = i * 4
                let point = coordinates[i]
                let feather = entrance >= 1 && departure <= 0 ? 1 :
                    smoothstep(0, 0.30, front - point.along - point.bend) *
                    smoothstep(0, 0.30, point.along - point.bend - tail)
                let alpha = Double(snow[pixel + 3])
                let background = 1 - alpha / 255 * feather
                for channel in pixel..<(pixel + 3) {
                    let scene = Double(mountain[channel]) * (1 - reveal) + Double(rim[channel]) * reveal
                    // The source's RGB is already premultiplied.
                    let colour = scene * background + Double(min(snow[channel], snow[pixel + 3])) * feather
                    picture[channel] = UInt8(clamping: Int(colour.rounded()))
                }
                picture[pixel + 3] = 255
            }
        }
        try stream.fileHandleForWriting.write(contentsOf: Data(picture))
        index += 1
    }
    decode.waitUntilExit()
    guard decode.terminationStatus == 0, index == 98 else { throw BakeError.movieDecode }
    try stream.fileHandleForWriting.close()
    encode.waitUntilExit()
    guard encode.terminationStatus == 0, rename(staging.path, output.path) == 0 else { throw BakeError.movieEncode }
    print("Wrote \(output.lastPathComponent) at \(width)×\(height), \(fps) fps (\(index) frames)")
}

try bake()
