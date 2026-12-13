import Accelerate
import CoreGraphics
import CoreText
import Foundation
import Metal

/// The mantra's three words as the session shows them under the linga, after the concept in images/text: the word
/// in carved Roman capitals (Cinzel), and beneath it the same word in Devanagari (Tiro Devanagari Sanskrit) between
/// two fine lines whose arrowheads point in to it. Drawn once into a texture that the sky shader composites
/// (Kindle.metal), with the specks of light each word gathers out of and dissolves back into.
final class MantraAtlas {
    struct Word { let latin: String; let devanagari: String }
    static let words = [Word(latin: "AUM", devanagari: "ॐ"),
                        Word(latin: "Namah", devanagari: "नमः"),      // Cinzel's lower case is small capitals
                        Word(latin: "Shivaya", devanagari: "शिवाय")]

    // The composition comes from the theme (Tokens.Mantra), which the Android port is to draw the same atlas from.
    // Layout in points of a 402 pt wide screen, drawn at 3 px a point ("ref px": a 1206 px wide screen).
    private typealias Composition = Tokens.Mantra
    static let screenWidth = CGFloat(Composition.screenWidth)
    static let scale = CGFloat(Composition.scale)
    static let slot = CGSize(width: Composition.slotWidth, height: Composition.slotHeight)   // one word's composition
    static let baseline = CGFloat(Composition.baseline)     // the Latin word's baseline, from the slot's top
    static let subline = CGFloat(Composition.subline)       // the middle of the Devanagari line
    static let split = CGFloat(Composition.split)           // above it the word, below it the Devanagari line
    static let latinSize = CGFloat(Composition.latinSize)
    static let latinTracking = CGFloat(Composition.latinTracking)   // in em
    static let devaSize = CGFloat(Composition.devanagariSize)
    static let capHeight = CGFloat(Composition.capHeight)   // Cinzel's capitals at 48 pt, roughly

    let texture: MTLTexture          // R the letters, G a close glow, B a wide glow; the words' slots stacked
    let specks: MTLBuffer            // float4 (x, y ref px within the slot, seed 0…1, word)
    let speckCount: Int
    let devHalf: [Float]             // half the width of each Devanagari word, ref px: the lines begin past it

    init?(device: MTLDevice) {
        let s = Self.scale
        let W = Int(Self.slot.width * s), H = Int(Self.slot.height * s)
        var rgba = [UInt8](repeating: 255, count: W * H * 4 * Self.words.count)
        var specks: [SIMD4<Float>] = []
        var devHalf: [Float] = []
        var rng = SpeckRandom(seed: 108)

        for (i, word) in Self.words.enumerated() {
            let (ink, half) = Self.draw(word, W: W, H: H)
            devHalf.append(Float(half * s))
            Self.writeMasks(ink, width: W, height: H, into: &rgba, at: i * W * H * 4)
            // specks: points of the letters themselves, more for the word than for its Devanagari line
            let splitY = Int(Self.split * s)
            for (region, count) in [(0..<splitY, Int(Composition.wordSpecks)),
                                    (splitY..<H, Int(Composition.devanagariSpecks))] {
                let inside = region.flatMap { y in (0..<W).lazy.filter { ink[y * W + $0] > 0.5 }.map { (x: $0, y: y) } }
                guard !inside.isEmpty else { continue }
                for _ in 0..<count {
                    let p = inside[Int(rng.next() * Double(inside.count)) % inside.count]
                    specks.append(SIMD4(Float(p.x) + 0.5, Float(p.y) + 0.5, Float(rng.next()), Float(i)))
                }
            }
        }

        let d = MTLTextureDescriptor.texture2DDescriptor(pixelFormat: .rgba8Unorm, width: W,
                                                         height: H * Self.words.count, mipmapped: false)
        d.usage = .shaderRead
        guard let texture = device.makeTexture(descriptor: d),
              let buffer = device.makeBuffer(bytes: specks, length: MemoryLayout<SIMD4<Float>>.stride * specks.count)
        else { return nil }
        texture.replace(region: MTLRegionMake2D(0, 0, W, H * Self.words.count), mipmapLevel: 0, withBytes: rgba,
                        bytesPerRow: W * 4)
        self.texture = texture
        self.specks = buffer
        self.speckCount = specks.count
        self.devHalf = devHalf
    }

    /// One slot of letter and glow masks for a word drawn independently of the painting.
    static func glowImage(for word: Word, subline: CGFloat) -> CGImage? {
        let width = Int(slot.width * scale), height = Int(slot.height * scale)
        let (ink, _) = draw(word, W: width, H: height, subline: subline)
        var rgba = [UInt8](repeating: 255, count: width * height * 4)
        writeMasks(ink, width: width, height: height, into: &rgba, at: 0)
        guard let provider = CGDataProvider(data: Data(rgba) as CFData),
              let space = CGColorSpace(name: CGColorSpace.linearSRGB),
              let image = CGImage(width: width, height: height, bitsPerComponent: 8, bitsPerPixel: 32,
                                  bytesPerRow: width * 4, space: space,
                                  bitmapInfo: CGBitmapInfo(rawValue: CGImageAlphaInfo.noneSkipLast.rawValue),
                                  provider: provider, decode: nil, shouldInterpolate: true,
                                  intent: .defaultIntent) else { return nil }
        return image
    }

    /// Aum's app lettering in display colors, with its halo baked into the image once.
    static let goldArtwork = words.map { word -> CGImage? in
        let rasterScale: CGFloat = 2
        let width = Int(slot.width * rasterScale), height = Int(slot.height * rasterScale)
        let (ink, _) = draw(word, W: width, H: height, rasterScale: rasterScale)
        let (close, wide) = bloomMasks(ink, width: width, height: height, rasterScale: rasterScale)
        let tone = Tokens.Color.AumLyric.self
        var rgba = [UInt8](repeating: 0, count: width * height * 4)
        for y in 0..<height {
            let point = CGFloat(y) / rasterScale
            let t = min(max((point - (baseline - capHeight)) / capHeight, 0), 1)
            let red = point > split ? tone.subtitle.red : tone.top.red + t * (tone.bottom.red - tone.top.red)
            let green = point > split ? tone.subtitle.green : tone.top.green + t * (tone.bottom.green - tone.top.green)
            let blue = point > split ? tone.subtitle.blue : tone.top.blue + t * (tone.bottom.blue - tone.top.blue)
            for x in 0..<width {
                let p = y * width + x, i = 4 * p
                let print = Double(ink[p])
                let glow = (Composition.goldCloseBloom * displayLight(close[p])
                    + Composition.goldWideBloom * displayLight(wide[p])) * (1 - print)
                rgba[i] = UInt8((print * red + glow * tone.halo.red) * 255 + 0.5)
                rgba[i + 1] = UInt8((print * green + glow * tone.halo.green) * 255 + 0.5)
                rgba[i + 2] = UInt8((print * blue + glow * tone.halo.blue) * 255 + 0.5)
                rgba[i + 3] = UInt8((print + glow) * 255 + 0.5)
            }
        }
        guard let provider = CGDataProvider(data: Data(rgba) as CFData),
              let space = CGColorSpace(name: CGColorSpace.sRGB) else { return nil }
        return CGImage(width: width, height: height, bitsPerComponent: 8, bitsPerPixel: 32,
                       bytesPerRow: width * 4, space: space,
                       bitmapInfo: CGBitmapInfo(rawValue: CGImageAlphaInfo.premultipliedLast.rawValue),
                       provider: provider, decode: nil, shouldInterpolate: true, intent: .defaultIntent)
    }

    // The glow masks hold linear light. Convert them as Shiva's lyric shader does.
    private static func displayLight(_ linear: Float) -> Double {
        linear <= 0.0031308 ? 12.92 * Double(linear) : 1.055 * pow(Double(linear), 1 / 2.4) - 0.055
    }

    private static func bloomMasks(_ ink: [Float], width: Int, height: Int, rasterScale: CGFloat) -> ([Float], [Float]) {
        let close = blur(ink, W: width, H: height, sigma: Composition.closeGlow * rasterScale,
                         gain: Float(Composition.closeGain))
        let wide = blur(ink, W: width, H: height, sigma: Composition.wideGlow * rasterScale,
                        gain: Float(Composition.wideGain))
        return (close, wide)
    }

    private static func writeMasks(_ ink: [Float], width: Int, height: Int, into rgba: inout [UInt8], at offset: Int) {
        let (close, wide) = bloomMasks(ink, width: width, height: height, rasterScale: scale)
        for p in ink.indices {
            let i = offset + p * 4
            rgba[i] = UInt8(min(ink[p] * 255 + 0.5, 255))
            rgba[i + 1] = UInt8(min(close[p] * 255 + 0.5, 255))
            rgba[i + 2] = UInt8(min(wide[p] * 255 + 0.5, 255))
        }
    }

    /// One word's composition as coverage 0…1, and the Devanagari word's half width in points.
    private static func draw(_ word: Word, W: Int, H: Int, subline: CGFloat = MantraAtlas.subline,
                             rasterScale: CGFloat = MantraAtlas.scale) -> ([Float], CGFloat) {
        let ctx = CGContext(data: nil, width: W, height: H, bitsPerComponent: 8, bytesPerRow: W,
                            space: CGColorSpaceCreateDeviceGray(), bitmapInfo: CGImageAlphaInfo.none.rawValue)!
        ctx.translateBy(x: 0, y: CGFloat(H))                // points, y down
        ctx.scaleBy(x: rasterScale, y: -rasterScale)
        ctx.textMatrix = CGAffineTransform(scaleX: 1, y: -1)
        ctx.setFillColor(gray: 1, alpha: 1)
        let cx = slot.width / 2

        func line(_ text: String, _ font: String, _ size: CGFloat, kern: CGFloat = 0) -> CTLine {
            var attrs: [NSAttributedString.Key: Any] = [
                .init(kCTFontAttributeName as String): CTFontCreateWithName(font as CFString, size, nil),
                .init(kCTForegroundColorFromContextAttributeName as String): true,
            ]
            if kern != 0 { attrs[.init(kCTKernAttributeName as String)] = kern }
            return CTLineCreateWithAttributedString(NSAttributedString(string: text, attributes: attrs))
        }

        // the word
        let kern = latinSize * latinTracking
        let latin = line(word.latin, Fonts.title, latinSize, kern: kern)
        let latinWidth = CGFloat(CTLineGetTypographicBounds(latin, nil, nil, nil)) - kern   // no trailing kern
        ctx.textPosition = CGPoint(x: cx - latinWidth / 2, y: baseline)
        CTLineDraw(latin, ctx)

        // the Devanagari word, centred on its own ink
        let deva = line(word.devanagari, Fonts.devanagari, devaSize)
        let ink = CTLineGetBoundsWithOptions(deva, .useGlyphPathBounds)
        ctx.textPosition = CGPoint(x: cx - ink.midX, y: subline + ink.midY)
        CTLineDraw(deva, ctx)

        // the fine lines either side, fading outward, their arrowheads pointing in to it
        let half: CGFloat = ink.width / 2
        let inner: CGFloat = half + Composition.lineInner
        let outer: CGFloat = max(latinWidth / 2 + Composition.lineBeyondWord, half + Composition.lineMin)
        for side in [-1.0, 1.0] as [CGFloat] {
            let tip = cx + side * inner
            ctx.beginPath()
            ctx.move(to: CGPoint(x: tip, y: subline))
            ctx.addLine(to: CGPoint(x: tip + side * 6, y: subline - 2.3))
            ctx.addLine(to: CGPoint(x: tip + side * 4.6, y: subline))
            ctx.addLine(to: CGPoint(x: tip + side * 6, y: subline + 2.3))
            ctx.closePath()
            ctx.fillPath()
            let steps = 80
            let start: CGFloat = 4.6
            let length: CGFloat = outer - inner - start
            let step: CGFloat = length / CGFloat(steps)
            for k in 0..<steps {
                let a: CGFloat = CGFloat(k) / CGFloat(steps)
                let near: CGFloat = start + a * length
                let x: CGFloat = side > 0 ? tip + near : tip - near - step
                ctx.setFillColor(gray: 1, alpha: CGFloat(pow(Double(1 - a), Composition.lineFade)))
                ctx.fill(CGRect(x: x, y: subline - Composition.lineThickness / 2, width: step + 0.05,
                                height: Composition.lineThickness))
            }
            ctx.setFillColor(gray: 1, alpha: 1)
        }

        let bytes = ctx.data!.bindMemory(to: UInt8.self, capacity: W * H)
        return ((0..<(W * H)).map { Float(bytes[$0]) / 255 }, half)
    }

    /// A gaussian blur, scaled by `gain` (so faint glow keeps its precision in 8 bits).
    private static func blur(_ src: [Float], W: Int, H: Int, sigma: CGFloat, gain: Float) -> [Float] {
        let r = Int(ceil(sigma * 3))
        var kernel = (-r...r).map { Float(exp(-Double($0 * $0) / (2 * Double(sigma * sigma)))) }
        let sum = kernel.reduce(0, +)
        kernel = kernel.map { $0 / sum }
        var a = src, out = [Float](repeating: 0, count: src.count)
        a.withUnsafeMutableBytes { ap in
            out.withUnsafeMutableBytes { op in
                var s = vImage_Buffer(data: ap.baseAddress, height: vImagePixelCount(H), width: vImagePixelCount(W),
                                      rowBytes: W * 4)
                var d = vImage_Buffer(data: op.baseAddress, height: vImagePixelCount(H), width: vImagePixelCount(W),
                                      rowBytes: W * 4)
                _ = vImageSepConvolve_PlanarF(&s, &d, nil, 0, 0, kernel, UInt32(kernel.count), kernel,
                                              UInt32(kernel.count), 0, 0, vImage_Flags(kvImageBackgroundColorFill))
            }
        }
        return out.map { min($0 * gain, 1) }
    }
}

/// SplitMix64: a small deterministic generator, so the specks fall the same way in the app and the preview.
private struct SpeckRandom {
    var state: UInt64
    init(seed: UInt64) { state = seed }
    mutating func next() -> Double {
        state &+= 0x9E37_79B9_7F4A_7C15
        var z = state
        z = (z ^ (z >> 30)) &* 0xBF58_476D_1CE4_E5B9
        z = (z ^ (z >> 27)) &* 0x94D0_49BB_1331_11EB
        return Double((z ^ (z >> 31)) >> 11) / Double(1 << 53)
    }
}
