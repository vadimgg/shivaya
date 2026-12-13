// Offline preview of "Shiva Shiva"'s sky: renders the app's own shader (KailashRenderer, Kailash.metal) frame by
// frame at exact times. No simulator, no dropped frames.
//
//   make preview-shiva FROM=0 TO=30            → build/previews/kailash.mp4: the sky at rest, as on the start screen
//   make session-shiva FROM=0 TO=60            → build/previews/shiva-session.mp4: with session choreography,
//                                                 with its sound: Shiva alone in the dark, his living aura growing
//                                                 through the drums and dancing with them, and with each
//                                                 "Shiva … Shiva" more of the universe he becomes aware of
//   build/tools/meditation-preview --stills 0,5,10 --out dir → PNGs at those times
//
// Options: --from S --to S --fps N --out PATH --stills a,b,c --session --aware A --shiva H
//          --sky-overrides DIR --storm-atlas PNG
// Use --shiva 0 for the night sky on the start screen.

import AppKit
import Foundation
import Metal

var from = 0.0, to = 30.0, fps = 60.0, outPath = "build/previews/kailash.mp4", stills: [Double] = [], session = false
var aware: Double?, shiva: Double?
var skyOverrides: URL?
var stormOverride: URL?
var it = CommandLine.arguments.dropFirst().makeIterator()
while let a = it.next() {
    switch a {
    case "--from": from = Double(it.next()!)!
    case "--to": to = Double(it.next()!)!
    case "--fps": fps = Double(it.next()!)!
    case "--out": outPath = it.next()!
    case "--stills": stills = it.next()!.split(separator: ",").map { Double($0)! }
    case "--session": session = true
    case "--aware": aware = Double(it.next()!)!
    case "--shiva": shiva = Double(it.next()!)!
    case "--sky-overrides": skyOverrides = URL(fileURLWithPath: it.next()!, isDirectory: true)
    case "--storm-atlas": stormOverride = URL(fileURLWithPath: it.next()!)
    // Older preview commands still pass these controls for the previous shader.
    case "--breath", "--presence", "--grow", "--beat", "--surge", "--prana": _ = Double(it.next()!)!
    default: fatalError("unknown option \(a)")
    }
}

let root = URL(fileURLWithPath: FileManager.default.currentDirectoryPath)
let shared = root.appendingPathComponent("shared/chant-assets")
KailashTuning.url = shared.appendingPathComponent("kailash.json")   // Kailash's numbers, before anything draws
let skyLayers: Set<String> = ["kailash-sky", "kailash-stars", "kailash-shiva", "kailash-shiva2", "kailash-shiva3"]

// iPhone 17 Pro: 1206×2622 px
let W = 1206, H = 2622

let device = MTLCreateSystemDefaultDevice()!
let library = try! device.makeLibrary(URL: root.appendingPathComponent("build/tools/meditation.metallib"))
guard let renderer = KailashRenderer(device: device, library: library, resource: { name, ext in
    let directory = skyLayers.contains(name) ? skyOverrides ?? shared : shared
    return directory.appendingPathComponent("\(name).\(ext)")
})
else { fatalError("could not build the sky renderer (run tools/kailash.py?)") }
let td = MTLTextureDescriptor.texture2DDescriptor(pixelFormat: KailashRenderer.pixelFormat, width: W, height: H,
                                                  mipmapped: false)
td.usage = [.renderTarget, .shaderRead]
td.storageMode = .shared
let target = device.makeTexture(descriptor: td)!
let timingURL = shared.appendingPathComponent("shiva-loop.json")
let timeline = session ? (try? Data(contentsOf: timingURL)).flatMap(ChantTimeline.init(json:)) : nil
let tuning = KailashTuning.current
let choreography = timeline.map { KailashChoreography(timeline: $0, tuning: tuning) }
let stormURL = stormOverride ?? shared.appendingPathComponent("kailash-storm.png")
let stormAtlas = session ? KailashRenderer.loadStormAtlas(stormURL, storm: tuning.storm, on: device) : nil
if session && (choreography == nil || stormAtlas == nil) {
    FileHandle.standardError.write(Data("Cannot render a Shiva session without its timings and Blender storm atlas.\n".utf8))
    exit(1)
}

enum PreviewError: Error {
    case gpuFrame
    case invalidVideoRange
    case videoEncoder(Int32)
}

func render(_ t: Double, into bytes: inout [UInt8]) throws {
    guard let cmd = renderer.queue.makeCommandBuffer() else { throw PreviewError.gpuFrame }
    var l = choreography?.light(at: t, stormAmount: 1) ?? KailashLight()
    if let aware { l.aware = aware }
    if let shiva { l.shiva = shiva }
    try renderer.draw(cmd, into: target, clock: t, light: l, stormAtlas: stormAtlas)
    cmd.commit()
    cmd.waitUntilCompleted()
    guard cmd.status == .completed else { throw cmd.error ?? PreviewError.gpuFrame }
    bytes.withUnsafeMutableBytes {
        target.getBytes($0.baseAddress!, bytesPerRow: W * 4, from: MTLRegionMake2D(0, 0, W, H), mipmapLevel: 0)
    }
}

var frame = [UInt8](repeating: 0, count: W * H * 4)
let sRGB = CGColorSpace(name: CGColorSpace.sRGB)!

if !stills.isEmpty {
    let dir = URL(fileURLWithPath: outPath)
    try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
    for t in stills {
        try render(t, into: &frame)
        let ctx = CGContext(data: &frame, width: W, height: H, bitsPerComponent: 8, bytesPerRow: W * 4, space: sRGB,
                            bitmapInfo: CGImageAlphaInfo.noneSkipFirst.rawValue | CGBitmapInfo.byteOrder32Little.rawValue)!
        let url = dir.appendingPathComponent(String(format: "t%06.2f.png", t))
        try! NSBitmapImageRep(cgImage: ctx.makeImage()!).representation(using: .png, properties: [:])!.write(to: url)
        print(url.path)
    }
    exit(0)
}

func renderVideo() throws {
    let frameCount = ((to - from) * fps).rounded()
    guard fps > 0, from >= 0, to > from, frameCount >= 1, frameCount < Double(Int.max) else {
        throw PreviewError.invalidVideoRange
    }
    let output = URL(fileURLWithPath: outPath)
    try FileManager.default.createDirectory(at: output.deletingLastPathComponent(), withIntermediateDirectories: true)
    let staging = output.deletingLastPathComponent().appendingPathComponent(".shiva-\(UUID().uuidString)")
        .appendingPathExtension(output.pathExtension)
    defer { try? FileManager.default.removeItem(at: staging) }
    let count = Int(frameCount)
    var arguments = ["-v", "error", "-f", "rawvideo", "-pix_fmt", "bgra", "-s", "\(W)x\(H)", "-r", String(fps), "-i", "-"]
    if let timeline {
        let trim = previewAudioTrim(timeline, from: from, duration: to - from)
        arguments += ["-stream_loop", "-1", "-i", shared.appendingPathComponent("shiva-loop.flac").path,
                      "-map", "0:v", "-map", "1:a", "-af", trim, "-t", String(to - from), "-c:a", "aac", "-b:a", "160k"]
    }
    arguments += ["-c:v", "libx264", "-preset", "medium", "-crf", "16", "-pix_fmt", "yuv420p", "-movflags", "+faststart", staging.path]
    let enc = previewFFmpeg(arguments)
    let stdin = Pipe()
    enc.standardInput = stdin
    signal(SIGPIPE, SIG_IGN)
    try enc.run()
    let writer = stdin.fileHandleForWriting
    defer {
        try? writer.close()
        enc.waitUntilExit()
    }
    let started = Date()
    for i in 0..<count {
        let t = from + Double(i) / fps
        try render(t, into: &frame)
        try frame.withUnsafeBytes { try writer.write(contentsOf: Data($0)) }
        if i % 120 == 0 { print(String(format: "frame %d/%d  t=%.2f  %.0fs", i, count, t, Date().timeIntervalSince(started))) }
    }
    try writer.close()
    enc.waitUntilExit()
    guard enc.terminationStatus == 0 else { throw PreviewError.videoEncoder(enc.terminationStatus) }
    // The finished video replaces the previous one in a single filesystem operation.
    guard rename(staging.path, output.path) == 0 else { throw POSIXError(POSIXErrorCode(rawValue: errno) ?? .EIO) }
}

do {
    try renderVideo()
    print("wrote \(outPath)")
} catch {
    FileHandle.standardError.write(Data("Preview failed: \(error)\n".utf8))
    exit(1)
}
