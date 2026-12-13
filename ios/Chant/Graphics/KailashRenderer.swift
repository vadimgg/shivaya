import Foundation
import ImageIO
import Metal
import MetalKit

/// Must match KailashU in Kailash.metal, field for field.
private struct KailashUniforms {
    var w, h, ox, oy, s, clock: Float
    var aware, shiva: Float
    var crownX, crownY, crownRadius, crownFeather, skyVisibility, starVisibility: Float
    var stormTime, stormAtlasTime, stormPhraseIndex, stormAmount: Float
    var gustAge, gustReach: Float
    var stormFrames, stormFPS, stormColumns, stormRows, stormLeadIn, stormLength, stormChroma: Float
}

/// Must match BloomU in Kailash.metal.
private struct BloomUniforms {
    var texel: SIMD2<Float>
    var step: SIMD2<Float>
    var threshold: Float = 0
    var sigma: Float = 0
    var bottomShade: Float = 0
}

/// Draws "Shiva Shiva"'s third picture, Kailash beneath the Milky Way (Kailash.metal), from the layers
/// tools/kailash.py writes, for the app's MTKView and the offline preview alike. The picture fills the screen's height,
/// centred, as Aum Namah Shivaya's painting does, so Kailash stands where its linga stands on every phone. A bloom lies
/// over it all: the picture is drawn apart, its bright light blurred at a quarter and an eighth of its size, and laid
/// back over it (Kailash.metal's bloom*), so whatever is bright glows softly, as the concept's snow does.
final class KailashRenderer {
    /// The baked storm clip's planes, packed to `storm`'s numbers (KailashTuning).
    final class StormAtlas {
        let blue: MTLTexture
        let chroma: MTLTexture?
        let storm: KailashTuning.Storm

        init(blue: MTLTexture, chroma: MTLTexture?, storm: KailashTuning.Storm) {
            self.blue = blue
            self.chroma = chroma
            self.storm = storm
        }
    }

    struct Reveal: Equatable {
        let origin: SIMD2<Float>
        let radius: Float
        let feather: Float
        let sky: Float
        let stars: Float
    }

    static let pixelFormat = MTLPixelFormat.bgra8Unorm   // composed in display values, with dither
    /// The canvas the layers are drawn on (px): Kailash.metal's geometry is measured in these.
    static let size = SIMD2<Double>(KailashTuning.current.canvas[0], KailashTuning.current.canvas[1])

    let device: MTLDevice
    let queue: MTLCommandQueue
    private let pipeline: MTLRenderPipelineState
    private let bright: MTLRenderPipelineState, blur: MTLRenderPipelineState, compose: MTLRenderPipelineState
    private let textures: [MTLTexture]
    private var scratch: Scratch?

    private struct Scratch {
        let scene, near, nearBlur, far, farBlur: MTLTexture
    }

    enum RenderError: Error {
        case scratchAllocation
        case renderEncoder
    }

    init?(device: MTLDevice, library: MTLLibrary, resource: (String, String) -> URL?) {
        guard let queue = device.makeCommandQueue(),
              let vertex = library.makeFunction(name: "kailashVertex") else { return nil }
        func stage(_ name: String, _ format: MTLPixelFormat) -> MTLRenderPipelineState? {
            let d = MTLRenderPipelineDescriptor()
            d.vertexFunction = vertex
            d.fragmentFunction = library.makeFunction(name: name)
            d.colorAttachments[0].pixelFormat = format
            return try? device.makeRenderPipelineState(descriptor: d)
        }
        guard let pipeline = stage("kailashFragment", Self.pixelFormat),
              let bright = stage("bloomBright", Self.glowFormat), let blur = stage("bloomBlur", Self.glowFormat),
              let compose = stage("bloomCompose", Self.pixelFormat) else { return nil }
        let loader = MTKTextureLoader(device: device)
        // read as stored (display values): the shader composes in them, as the painting is
        func texture(_ name: String) -> MTLTexture? {
            guard let url = resource("kailash-\(name)", "png") else { return nil }
            return try? loader.newTexture(URL: url, options: [
                .SRGB: false, .generateMipmaps: true, .textureStorageMode: MTLStorageMode.private.rawValue,
            ])
        }
        let names = ["sky", "shiva", "stars", "mountain", "mist", "halo", "shiva2", "shiva3", "snow-ridges"]
        let textures = names.compactMap(texture)
        guard textures.count == names.count else { return nil }
        self.device = device
        self.queue = queue
        self.pipeline = pipeline
        self.bright = bright
        self.blur = blur
        self.compose = compose
        self.textures = textures
    }

    /// The storm atlas at `url` (and its colour planes beside it, when baked), if packed to `storm`'s numbers.
    static func loadStormAtlas(_ url: URL, storm: KailashTuning.Storm, on device: MTLDevice) -> StormAtlas? {
        let size = storm.atlasSize, chromaSize = storm.chromaSize
        guard let blue = loadGrayTexture(url, width: size.width, height: size.height, on: device) else { return nil }
        let chromaURL = url.deletingLastPathComponent()
            .appendingPathComponent(url.deletingPathExtension().lastPathComponent + "-chroma.png")
        let chroma = loadGrayTexture(chromaURL, width: chromaSize.width, height: chromaSize.height, on: device)
        return StormAtlas(blue: blue, chroma: chroma, storm: storm)
    }

    private static func loadGrayTexture(_ url: URL, width: Int, height: Int, on device: MTLDevice) -> MTLTexture? {
        // Each plane uses one byte per pixel. Upload the PNG's gray values directly.
        guard let source = CGImageSourceCreateWithURL(url as CFURL, nil),
              let image = CGImageSourceCreateImageAtIndex(source, 0, nil),
              image.width == width, image.height == height, image.bitsPerPixel == 8,
              image.colorSpace?.model == .monochrome, image.alphaInfo == .none,
              let data = image.dataProvider?.data,
              CFDataGetLength(data) >= image.height * image.bytesPerRow,
              let bytes = CFDataGetBytePtr(data) else { return nil }

        let descriptor = MTLTextureDescriptor.texture2DDescriptor(
            pixelFormat: .r8Unorm, width: image.width, height: image.height, mipmapped: false
        )
        descriptor.usage = .shaderRead
        descriptor.storageMode = .shared
        guard let texture = device.makeTexture(descriptor: descriptor) else { return nil }
        texture.replace(region: MTLRegionMake2D(0, 0, image.width, image.height),
                        mipmapLevel: 0, withBytes: bytes, bytesPerRow: image.bytesPerRow)
        return texture
    }

    /// The glow is kept finer than the picture's 8 bits, so its soft edges never band over the dark sky.
    private static let glowFormat = MTLPixelFormat.rgba16Float

    private func make(_ w: Int, _ h: Int, _ format: MTLPixelFormat) -> MTLTexture? {
        let d = MTLTextureDescriptor.texture2DDescriptor(pixelFormat: format, width: max(w, 1), height: max(h, 1),
                                                         mipmapped: false)
        d.usage = [.renderTarget, .shaderRead]
        d.storageMode = .private
        return device.makeTexture(descriptor: d)
    }

    private func pass(_ cmd: MTLCommandBuffer, into target: MTLTexture, _ body: (MTLRenderCommandEncoder) -> Void) throws {
        let p = MTLRenderPassDescriptor()
        p.colorAttachments[0].texture = target
        p.colorAttachments[0].loadAction = .dontCare
        p.colorAttachments[0].storeAction = .store
        guard let enc = cmd.makeRenderCommandEncoder(descriptor: p) else { throw RenderError.renderEncoder }
        body(enc)
        enc.endEncoding()
    }

    private func run(_ enc: MTLRenderCommandEncoder, _ state: MTLRenderPipelineState, _ u: BloomUniforms,
                     _ sources: [MTLTexture]) {
        var u = u
        enc.setRenderPipelineState(state)
        enc.setFragmentBytes(&u, length: MemoryLayout<BloomUniforms>.stride, index: 0)
        enc.setFragmentTextures(sources, range: 0..<sources.count)
        enc.drawPrimitives(type: .triangle, vertexStart: 0, vertexCount: 3)
    }

    /// Draws the picture with its bloom into `target` (the screen's drawable, or the preview's texture), filling it.
    func draw(_ cmd: MTLCommandBuffer, into target: MTLTexture, clock: Double,
              light: KailashLight, stormAtlas: StormAtlas? = nil, reveal: Reveal? = nil, bottomShade: Float = 0) throws {
        let w = target.width, h = target.height
        if scratch?.scene.width != w || scratch?.scene.height != h {
            scratch = nil
            guard let scene = make(w, h, Self.pixelFormat),
                  let near = make(w / 4, h / 4, Self.glowFormat),
                  let nearBlur = make(w / 4, h / 4, Self.glowFormat),
                  let far = make(w / 8, h / 8, Self.glowFormat),
                  let farBlur = make(w / 8, h / 8, Self.glowFormat) else { throw RenderError.scratchAllocation }
            scratch = Scratch(scene: scene, near: near, nearBlur: nearBlur, far: far, farBlur: farBlur)
        }
        guard let scratch else { throw RenderError.scratchAllocation }
        let (scene, near, far) = (scratch.scene, scratch.near, scratch.far)
        try pass(cmd, into: scene) {
            encode($0, clock: clock, w: Double(w), h: Double(h), light: light, stormAtlas: stormAtlas, reveal: reveal)
        }
        // its bright light at a quarter of its size, blurred both ways (σ 3 px there ≈ 12 on the screen)
        try pass(cmd, into: near) { run($0, bright, BloomUniforms(texel: texel(near), step: texel(scene)), [scene]) }
        try blurGlow(cmd, texture: near, scratch: scratch.nearBlur, sigma: 3)
        // and at an eighth, wider (σ 4 px there ≈ 32 on the screen)
        try pass(cmd, into: far) {
            run($0, bright, BloomUniforms(texel: texel(far), step: texel(near) * 0.5, threshold: -1), [near])
        }
        try blurGlow(cmd, texture: far, scratch: scratch.farBlur, sigma: 4)
        try pass(cmd, into: target) {
            run($0, compose, BloomUniforms(texel: texel(target), step: .zero, bottomShade: bottomShade), [scene, near, far])
        }
    }

    private func texel(_ texture: MTLTexture) -> SIMD2<Float> {
        SIMD2(1 / Float(texture.width), 1 / Float(texture.height))
    }

    private func blurGlow(_ cmd: MTLCommandBuffer, texture: MTLTexture, scratch: MTLTexture, sigma: Float) throws {
        let sourceTexel = texel(texture), scratchTexel = texel(scratch)
        try pass(cmd, into: scratch) {
            run($0, blur, BloomUniforms(texel: scratchTexel, step: SIMD2(sourceTexel.x, 0), sigma: sigma), [texture])
        }
        try pass(cmd, into: texture) {
            run($0, blur, BloomUniforms(texel: sourceTexel, step: SIMD2(0, scratchTexel.y), sigma: sigma), [scratch])
        }
    }

    private func encode(_ enc: MTLRenderCommandEncoder, clock: Double, w: Double, h: Double,
                        light: KailashLight, stormAtlas: StormAtlas?, reveal: Reveal?) {
        let s = h / Self.size.y
        var u = KailashUniforms(w: Float(w), h: Float(h), ox: Float(w / 2 - Self.size.x / 2 * s), oy: 0, s: Float(s),
                                clock: Float(clock.truncatingRemainder(dividingBy: 3600)),
                                aware: Float(light.aware), shiva: Float(light.shiva),
                                crownX: reveal?.origin.x ?? 0, crownY: reveal?.origin.y ?? 0,
                                crownRadius: reveal?.radius ?? 0, crownFeather: reveal?.feather ?? 0,
                                skyVisibility: reveal?.sky ?? 1, starVisibility: reveal?.stars ?? 1,
                                stormTime: Float(light.storm?.time ?? 0), stormAtlasTime: Float(light.storm?.atlasTime ?? 0),
                                stormPhraseIndex: Float(light.storm?.phraseIndex ?? 0), stormAmount: Float(light.storm?.amount ?? 0),
                                gustAge: Float(light.gust),
                                gustReach: Float(light.gust >= 0 ? ShivaGusts.reach(age: light.gust) : -1),
                                // no atlas: no frames, so the shader plays no baked storm
                                stormFrames: Float(stormAtlas?.storm.frames ?? 0), stormFPS: Float(stormAtlas?.storm.fps ?? 1),
                                stormColumns: Float(stormAtlas?.storm.columns ?? 1), stormRows: Float(stormAtlas?.storm.rows ?? 1),
                                stormLeadIn: Float(stormAtlas?.storm.leadIn ?? 0),
                                stormLength: Float(stormAtlas?.storm.length ?? 0),
                                stormChroma: stormAtlas?.chroma == nil ? 0 : 1)
        enc.setRenderPipelineState(pipeline)
        enc.setFragmentBytes(&u, length: MemoryLayout<KailashUniforms>.stride, index: 0)
        enc.setFragmentTextures(textures, range: 0..<textures.count)
        enc.setFragmentTexture(stormAtlas?.blue ?? textures[0], index: textures.count)
        enc.setFragmentTexture(stormAtlas?.chroma ?? textures[0], index: textures.count + 1)
        enc.drawPrimitives(type: .triangle, vertexStart: 0, vertexCount: 3)
    }
}
