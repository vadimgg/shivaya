import Metal
import MetalKit

/// Must match TextU in Kindle.metal, field for field.
struct TextUniforms {
    var word0, word1, word2: SIMD4<Float>
    var w, h, k, ox, oy, sw, sh, split, base, cap, rise, clock, voice: Float
}

/// Must match KindleU in Kindle.metal, field for field.
struct KindleUniforms {
    var w, h, ox, oy, s, iw, ih, progress, gain, presence, voice, energy, clock, entering, fall, fallTime, charge, fed,
        glowing, cosmos, seed, resting, dropTop, quiet, quietRim, dim, hang, pull, impactX, impactY: Float
}

/// Draws the sky and the mantra's words (Kindle.metal) for the app's MTKView and the offline preview alike.
final class KindleRenderer {
    static let pixelFormat = MTLPixelFormat.bgra8Unorm   // sRGB encoding is done in the shader, with dither
    /// The painting's size (image px), as tools/awaken.py writes its layers: Kindle.metal's geometry is in these px.
    static let imageSize = SIMD2<Double>(AumTuning.current.canvas[0], AumTuning.current.canvas[1])
    /// The bright point at the linga's foot (image px).
    static let base = SIMD2<Double>(AumTuning.current.base[0], AumTuning.current.base[1])
    static let fill = 1.15                               // painting height, in screen heights
    /// Where the drop lands on the painting (image px).
    private static let dropImpact = SIMD2<Double>(AumTuning.current.dropImpact[0], AumTuning.current.dropImpact[1])

    private static func placement(w: Double, h: Double, baseY: Double) -> (origin: SIMD2<Double>, scale: Double) {
        let scale = h / imageSize.y * fill
        return (SIMD2(w / 2 - base.x * scale, h * baseY - base.y * scale), scale)
    }

    /// The shader's drop endpoint projected into the full drawable.
    static func dropImpact(in size: CGSize, baseY: Double) -> CGPoint {
        let (origin, scale) = placement(w: size.width, h: size.height, baseY: baseY)
        let hit = origin + dropImpact * scale
        return CGPoint(x: hit.x, y: hit.y)
    }

    /// The image y on screen at `y` (a fraction of the screen's height), with the linga's foot at `baseY`.
    static func imageY(atScreenFraction y: Double, baseY: Double) -> Double {
        base.y + (y - baseY) * imageSize.y / fill
    }

    let device: MTLDevice
    let queue: MTLCommandQueue
    private let pipeline: MTLRenderPipelineState
    private let speckPipeline: MTLRenderPipelineState
    private let frames: [MTLTexture]
    private let rest: MTLTexture
    private let map: MTLTexture
    private let marks: MTLTexture
    private let atlas: MantraAtlas

    init?(device: MTLDevice, library: MTLLibrary, resource: (String, String) -> URL?) {
        guard let queue = device.makeCommandQueue() else { return nil }
        let d = MTLRenderPipelineDescriptor()
        d.vertexFunction = library.makeFunction(name: "kindleVertex")
        d.fragmentFunction = library.makeFunction(name: "kindleFragment")
        d.colorAttachments[0].pixelFormat = Self.pixelFormat
        guard let pipeline = try? device.makeRenderPipelineState(descriptor: d) else { return nil }
        let sd = MTLRenderPipelineDescriptor()                   // the specks, added on
        sd.vertexFunction = library.makeFunction(name: "speckVertex")
        sd.fragmentFunction = library.makeFunction(name: "speckFragment")
        sd.colorAttachments[0].pixelFormat = Self.pixelFormat
        sd.colorAttachments[0].isBlendingEnabled = true
        sd.colorAttachments[0].sourceRGBBlendFactor = .one
        sd.colorAttachments[0].destinationRGBBlendFactor = .one
        sd.colorAttachments[0].sourceAlphaBlendFactor = .zero
        sd.colorAttachments[0].destinationAlphaBlendFactor = .one
        guard let speckPipeline = try? device.makeRenderPipelineState(descriptor: sd),
              let atlas = MantraAtlas(device: device) else { return nil }
        let loader = MTKTextureLoader(device: device)
        func texture(_ name: String, srgb: Bool, mipmaps: Bool) -> MTLTexture? {
            guard let url = resource(name, "png") else { return nil }
            return try? loader.newTexture(URL: url, options: [
                .SRGB: srgb, .generateMipmaps: mipmaps, .textureStorageMode: MTLStorageMode.private.rawValue,
            ])
        }
        // the layers of light, and the stone's mask, with mipmaps: the shader reads them blurred too (the aura's soft
        // glow apart from its fine light; how near the stone)
        let frames = (0..<5).compactMap { texture("awaken-\($0)", srgb: true, mipmaps: true) }
        guard frames.count == 5, let rest = texture("awaken-rest", srgb: true, mipmaps: true),
              let map = texture("awaken-map", srgb: false, mipmaps: false),
              let marks = texture("awaken-marks", srgb: false, mipmaps: true) else { return nil }
        assert(frames.allSatisfy { $0.width == Int(Self.imageSize.x) && $0.height == Int(Self.imageSize.y) },
               "the awaken-* layers must be \(Self.imageSize) px: Kindle.metal's geometry is measured in them")
        self.device = device
        self.queue = queue
        self.pipeline = pipeline
        self.speckPipeline = speckPipeline
        self.frames = frames
        self.rest = rest
        self.map = map
        self.marks = marks
        self.atlas = atlas
    }

    /// `w`, `h`: drawable px; the linga's foot sits at `baseY` and the words' baseline at `titleY` (fractions of
    /// the height), centred.
    func encode(_ enc: MTLRenderCommandEncoder, _ l: KindleLight, w: Double, h: Double, baseY: Double,
                titleY: Double) {
        let (origin, scale) = Self.placement(w: w, h: h, baseY: baseY)
        var u = KindleUniforms(
            w: Float(w), h: Float(h),
            ox: Float(origin.x), oy: Float(origin.y), s: Float(scale),
            iw: Float(Self.imageSize.x), ih: Float(Self.imageSize.y),
            progress: Float(l.progress), gain: Float(l.gain), presence: Float(l.presence), voice: Float(l.voice),
            energy: Float(l.energy.truncatingRemainder(dividingBy: 3600)),
            clock: Float(l.clock.truncatingRemainder(dividingBy: 3600)),
            entering: Float(l.entering), fall: Float(l.fall), fallTime: Float(l.dropTime), charge: Float(l.charge),
            fed: Float(l.fed), glowing: Float(l.glowing), cosmos: Float(l.cosmos), seed: Float(l.seed),
            resting: Float(l.resting), dropTop: Float(l.dropTop), quiet: Float(l.quiet), quietRim: Float(l.quietRim),
            dim: Float(l.dim), hang: Float(l.hang), pull: Float(l.pull),
            impactX: Float(Self.dropImpact.x), impactY: Float(Self.dropImpact.y))
        var text = textUniforms(l.words, w: w, h: h, titleY: titleY, clock: u.clock, voice: u.voice)

        enc.setRenderPipelineState(pipeline)
        enc.setFragmentBytes(&u, length: MemoryLayout<KindleUniforms>.stride, index: 0)
        enc.setFragmentBytes(&text, length: MemoryLayout<TextUniforms>.stride, index: 2)
        enc.setFragmentTexture(map, index: 0)
        enc.setFragmentTexture(marks, index: 1)
        enc.setFragmentTexture(atlas.texture, index: 2)
        enc.setFragmentTextures(frames, range: 3..<8)
        enc.setFragmentTexture(rest, index: 8)
        enc.drawPrimitives(type: .triangle, vertexStart: 0, vertexCount: 3)

        guard l.words.contains(where: { $0.x > 0.001 && $0.y < 0.999 }) else { return }   // no word forming or going
        enc.setRenderPipelineState(speckPipeline)
        enc.setVertexBuffer(atlas.specks, offset: 0, index: 0)
        enc.setVertexBytes(&text, length: MemoryLayout<TextUniforms>.stride, index: 1)
        enc.drawPrimitives(type: .point, vertexStart: 0, vertexCount: atlas.speckCount)
    }

    /// The words' states, and where MantraAtlas's compositions sit on the drawable.
    private func textUniforms(_ words: [SIMD4<Float>], w: Double, h: Double, titleY: Double, clock: Float,
                              voice: Float) -> TextUniforms {
        let ref = Double(MantraAtlas.scale)
        let k = w / (Double(MantraAtlas.screenWidth) * ref)
        func word(_ i: Int) -> SIMD4<Float> { SIMD4(words[i].x, words[i].y, words[i].z, atlas.devHalf[i]) }
        return TextUniforms(
            word0: word(0), word1: word(1), word2: word(2),
            w: Float(w), h: Float(h), k: Float(k),
            ox: Float(w / 2 - Double(MantraAtlas.slot.width) * ref / 2 * k),
            oy: Float(h * titleY - Double(MantraAtlas.baseline) * ref * k),
            sw: Float(Double(MantraAtlas.slot.width) * ref), sh: Float(Double(MantraAtlas.slot.height) * ref),
            split: Float(Double(MantraAtlas.split) * ref), base: Float(Double(MantraAtlas.baseline) * ref),
            cap: Float(Double(MantraAtlas.capHeight) * ref), rise: 18, clock: clock, voice: voice)
    }
}
