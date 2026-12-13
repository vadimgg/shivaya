// Offline preview of the session screen: renders the app's own sky (KindleRenderer, with the mantra's words) and its
// count, frame by frame at exact chant times, and muxes the chant audio. No simulator, no dropped frames.
//
//   make preview FROM=0 TO=36                       → build/previews/aum.mp4
//   build/tools/preview --stills 3.5,8,15 --out dir → PNGs at those chant times
//
// Options: --from S --to S --fps N --out PATH --stills a,b,c --no-count --target N (session length, default 108)

import AppKit
import Foundation
import Metal
import SwiftUI

var from = 0.0, to = 36.0, fps = 60.0, outPath = "build/previews/aum.mp4", stills: [Double] = []
var drawCount = true, target = 108
var it = CommandLine.arguments.dropFirst().makeIterator()
while let a = it.next() {
    switch a {
    case "--from": from = Double(it.next()!)!
    case "--to": to = Double(it.next()!)!
    case "--fps": fps = Double(it.next()!)!
    case "--out": outPath = it.next()!
    case "--stills": stills = it.next()!.split(separator: ",").map { Double($0)! }
    case "--no-count": drawCount = false
    case "--target": target = Int(it.next()!)!
    default: fatalError("unknown option \(a)")
    }
}

let root = URL(fileURLWithPath: FileManager.default.currentDirectoryPath)
let fonts = root.appendingPathComponent("shared/fonts")   // both apps' typefaces
let shared = root.appendingPathComponent("shared/chant-assets")
AumTuning.url = shared.appendingPathComponent("aum.json")       // Aum's numbers, before anything draws
let audio = shared.appendingPathComponent("chant-loop.flac")

let timeline = ChantTimeline(json: try! Data(contentsOf: shared.appendingPathComponent("chant-loop.json")))!
Fonts.register { fonts.appendingPathComponent("\($0).ttf") }

// iPhone 17 Pro: 402×874 pt at 3×
let W = 1206, H = 2622, ppx = 3.0
let ptW = Double(W) / ppx, ptH = Double(H) / ppx

// MARK: Voice level, as ChantSession.sampleLevel computes it from the player's meters (once per frame)

func decodeMono(from start: Double, duration: Double, rate: Int) -> [Float] {
    let trim = previewAudioTrim(timeline, from: start, duration: duration)
    let p = previewFFmpeg(["-v", "error", "-stream_loop", "-1", "-i", audio.path,
                           "-af", trim, "-ac", "1", "-ar", String(rate), "-f", "f32le", "-"])
    let pipe = Pipe()
    p.standardOutput = pipe
    try! p.run()
    let data = pipe.fileHandleForReading.readDataToEndOfFile()
    p.waitUntilExit()
    precondition(p.terminationStatus == 0, "FFmpeg could not decode the preview audio.")
    var lead = [Float](repeating: 0, count: start < 0 ? Int(-start * Double(rate)) : 0)
    data.withUnsafeBytes { lead.append(contentsOf: $0.bindMemory(to: Float.self)) }
    return lead
}

func levels(times: [Double]) -> [Double] {
    guard let first = times.first, let last = times.last else { return [] }
    let rate = 48000, warm = 2.0
    let pcm = decodeMono(from: first - warm, duration: last - first + warm + 0.1, rate: rate)
    func target(_ t: Double) -> Double {
        let end = Int((t - (first - warm)) * Double(rate)), n = 1024
        guard end - n >= 0, end <= pcm.count else { return 0 }
        var s: Float = 0
        for i in (end - n)..<end { s += pcm[i] * pcm[i] }
        let db = 10 * log10(Double(s) / Double(n) + 1e-12)
        return min(max((db + 42) / 36, 0), 1)
    }
    var level = 0.0, out: [Double] = []
    var t = first - warm
    while t < first - 1e-9 {                      // let the smoothing settle
        let g = target(t); level += (g - level) * (g > level ? 0.25 : 0.06); t += 1 / fps
    }
    for t in times {
        let g = target(t); level += (g - level) * (g > level ? 0.25 : 0.06); out.append(level)
    }
    return out
}

// MARK: Metal

let device = MTLCreateSystemDefaultDevice()!
let library = try! device.makeLibrary(URL: root.appendingPathComponent("build/tools/sky.metallib"))
let resource = { (name: String, ext: String) in shared.appendingPathComponent("\(name).\(ext)") }
guard let kindle = KindleRenderer(device: device, library: library, resource: resource)
else { fatalError("could not build the sky renderer (textures in shared/chant-assets?)") }
let queue = kindle.queue
let td = MTLTextureDescriptor.texture2DDescriptor(pixelFormat: KindleRenderer.pixelFormat, width: W, height: H,
                                                  mipmapped: false)
td.usage = [.renderTarget, .shaderRead]
td.storageMode = .shared
let target2D = device.makeTexture(descriptor: td)!

func renderSky(_ t: Double, level: Double, into bytes: inout [UInt8]) {
    let pass = MTLRenderPassDescriptor()
    pass.colorAttachments[0].texture = target2D
    pass.colorAttachments[0].loadAction = .clear
    pass.colorAttachments[0].storeAction = .store
    pass.colorAttachments[0].clearColor = MTLClearColor(red: 0, green: 0, blue: 0, alpha: 1)
    let cmd = queue.makeCommandBuffer()!
    let enc = cmd.makeRenderCommandEncoder(descriptor: pass)!
    kindle.encode(enc, KindleLight(timeline, t: t, level: level), w: Double(W), h: Double(H), baseY: Stage.kindleY,
                  titleY: Stage.sessionWordY)
    enc.endEncoding()
    cmd.commit()
    cmd.waitUntilCompleted()
    bytes.withUnsafeMutableBytes {
        target2D.getBytes($0.baseAddress!, bytesPerRow: W * 4, from: MTLRegionMake2D(0, 0, W, H), mipmapLevel: 0)
    }
}

// MARK: The count, drawn by the app's own SwiftUI view (the words are the sky's)

struct Overlay: View {
    let t: Double
    var body: some View {
        CountLabel(count: min(timeline.started(at: t), target), target: target)
            .environment(\.ink, .of(.aumNamahShivaya))
            .position(x: ptW / 2, y: ptH * 0.871)
            .frame(width: ptW, height: ptH)
    }
}

let sRGB = CGColorSpace(name: CGColorSpace.sRGB)!
@MainActor func composite(_ t: Double, into bytes: inout [UInt8]) {
    guard drawCount else { return }
    let r = ImageRenderer(content: Overlay(t: t))
    r.scale = ppx
    guard let cg = r.cgImage else { return }
    bytes.withUnsafeMutableBytes { raw in
        let ctx = CGContext(data: raw.baseAddress, width: W, height: H, bitsPerComponent: 8, bytesPerRow: W * 4,
                            space: sRGB, bitmapInfo: CGImageAlphaInfo.premultipliedFirst.rawValue
                                | CGBitmapInfo.byteOrder32Little.rawValue)!
        ctx.draw(cg, in: CGRect(x: 0, y: 0, width: W, height: H))
    }
}

// MARK: Output

var frame = [UInt8](repeating: 0, count: W * H * 4)

if !stills.isEmpty {
    let dir = URL(fileURLWithPath: outPath)
    try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
    let lv = levels(times: stills)
    for (i, t) in stills.enumerated() {
        renderSky(t, level: lv[i], into: &frame)
        MainActor.assumeIsolated { composite(t, into: &frame) }
        let ctx = CGContext(data: &frame, width: W, height: H, bitsPerComponent: 8, bytesPerRow: W * 4, space: sRGB,
                            bitmapInfo: CGImageAlphaInfo.noneSkipFirst.rawValue | CGBitmapInfo.byteOrder32Little.rawValue)!
        let rep = NSBitmapImageRep(cgImage: ctx.makeImage()!)
        let url = dir.appendingPathComponent(String(format: "t%06.2f.png", t))
        try! rep.representation(using: .png, properties: [:])!.write(to: url)
        print(url.path)
    }
    exit(0)
}

let count = Int(((to - from) * fps).rounded())
let output = URL(fileURLWithPath: outPath)
try FileManager.default.createDirectory(at: output.deletingLastPathComponent(), withIntermediateDirectories: true)
let times = (0..<count).map { from + Double($0) / fps }
let lv = levels(times: times)

let enc = previewFFmpeg(["-v", "error", "-y",
                 "-f", "rawvideo", "-pix_fmt", "bgra", "-s", "\(W)x\(H)", "-r", String(fps), "-i", "-",
                 "-stream_loop", "-1", "-i", audio.path, "-map", "0:v", "-map", "1:a",
                 "-af", previewAudioTrim(timeline, from: from, duration: to - from), "-t", String(to - from),
                 "-c:v", "libx264", "-preset", "medium", "-crf", "16",
                 "-pix_fmt", "yuv420p", "-c:a", "aac", "-b:a", "192k", "-shortest", "-movflags", "+faststart", outPath])
let stdin = Pipe()
enc.standardInput = stdin
try! enc.run()
let started = Date()
for (i, t) in times.enumerated() {
    renderSky(t, level: lv[i], into: &frame)
    MainActor.assumeIsolated { composite(t, into: &frame) }
    frame.withUnsafeBytes { stdin.fileHandleForWriting.write(Data($0)) }
    if i % 120 == 0 { print(String(format: "frame %d/%d  t=%.2f  %.0fs", i, count, t, Date().timeIntervalSince(started))) }
}
try! stdin.fileHandleForWriting.close()
enc.waitUntilExit()
print("wrote \(outPath)")
