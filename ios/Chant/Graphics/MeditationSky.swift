import MetalKit
import SwiftUI

/// "Shiva Shiva"'s sky: the user's picture, Kailash beneath the Milky Way, quietly alive (KailashRenderer.swift,
/// Kailash.metal). Its motion is slow, so 30 frames a second are enough; nothing is drawn while the app isn't active.
///
/// In a session, `state` supplies the chant's lighting and how alive the scenery is (1 alive … 0 held).
/// The scenery eases to a hold at pause or in stillness. The storm follows the recording clock.
struct MeditationSky: UIViewRepresentable {
    struct State {
        var life = 1.0
        var light = KailashLight()
        var reveal: KailashRenderer.Reveal?
    }
    let framesPerSecond: Int
    var state: (() -> State)?
    var stormAtlas: KailashRenderer.StormAtlas?

    /// One renderer, its textures loaded once.
    static let renderer: KailashRenderer? = {
        guard let device = MTLCreateSystemDefaultDevice(), let library = device.makeDefaultLibrary() else { return nil }
        return KailashRenderer(device: device, library: library) { Bundle.main.url(forResource: $0, withExtension: $1) }
    }()

    func makeCoordinator() -> Coordinator { Coordinator() }

    func makeUIView(context: Context) -> MTKView {
        let view = MTKView(frame: .zero, device: Self.renderer?.device)
        view.colorPixelFormat = KailashRenderer.pixelFormat
        view.clearColor = MTLClearColor(red: 0, green: 0, blue: 0, alpha: 0)
        view.preferredFramesPerSecond = framesPerSecond
        view.isOpaque = false
        view.layer.isOpaque = false
        view.backgroundColor = .clear
        view.isUserInteractionEnabled = false
        view.delegate = context.coordinator
        context.coordinator.state = state
        context.coordinator.stormAtlas = stormAtlas
        context.coordinator.view = view
        return view
    }

    func updateUIView(_ view: MTKView, context: Context) {
        context.coordinator.state = state
        context.coordinator.stormAtlas = stormAtlas
        if view.preferredFramesPerSecond != framesPerSecond {
            view.preferredFramesPerSecond = framesPerSecond
        }
    }

    final class Coordinator: NSObject, MTKViewDelegate {
        weak var view: MTKView? { didSet { apply() } }
        var state: (() -> State)?
        var stormAtlas: KailashRenderer.StormAtlas? {
            didSet { if oldValue !== stormAtlas { frames.forget() } }
        }
        private var activity: AppActivity?
        private var frames = FrameSkip<HeldFrame>()
        private var last = CACurrentMediaTime()
        private var clock = 0.0                 // the picture's own time: it runs only as fast as it is alive
        private var life = 1.0
        private var light: KailashLight?

        /// What a held frame shows (the picture's motion stopped): it changes only as his awareness grows, by steps
        /// of 1/250, or as the storm, the reveal or a gust moves.
        private struct HeldFrame: Equatable {
            let aware: Int
            let shiva: Double
            let storm: ShivaStorm?
            let reveal: KailashRenderer.Reveal?
            let gust: Double
        }

        override init() {
            super.init()
            activity = AppActivity { [weak self] _ in self?.apply() }
        }

        private func apply() {
            last = CACurrentMediaTime()
            view?.isPaused = activity?.state == .inactive
            frames.forget()
        }

        func mtkView(_ view: MTKView, drawableSizeWillChange size: CGSize) { frames.forget() }

        func draw(in view: MTKView) {
            let now = CACurrentMediaTime()
            let dt = min(max(now - last, 0), 0.1)
            last = now
            let goal = state?() ?? State()
            let shown = advance(toward: goal, by: dt)
            let key = life == 0 ? HeldFrame(aware: Int((shown.aware * 250).rounded()), shiva: shown.shiva,
                                            storm: shown.storm, reveal: goal.reveal, gust: shown.gust) : nil
            guard frames.needsDrawing(key) else { return }
            guard let renderer = MeditationSky.renderer, let drawable = view.currentDrawable,
                  let cmd = renderer.queue.makeCommandBuffer() else { return }
            do {
                try renderer.draw(cmd, into: drawable.texture, clock: clock, light: shown, stormAtlas: stormAtlas,
                                  reveal: goal.reveal, bottomShade: 0.5)
            } catch {
                frames.forget()
                return
            }
            cmd.present(drawable)
            cmd.commit()
            frames.drew(key)
        }

        /// The motion eases toward how alive it should be (~1 s to settle), and its time never runs backwards; the
        /// light eases too while it moves, and is taken as it is while held.
        private func advance(toward goal: State, by dt: Double) -> KailashLight {
            life += (goal.life - life) * min(dt / 0.35, 1)
            if goal.life <= 0 && life < 0.003 { life = 0 }
            clock += dt * life
            var shown = light ?? goal.light
            let ease = light == nil || life == 0 ? 1 : min(dt / 0.3, 1)
            shown.aware += (goal.light.aware - shown.aware) * ease
            shown.shiva += (goal.light.shiva - shown.shiva) * ease
            shown.storm = goal.light.storm
            shown.gust = goal.light.gust
            light = shown
            return shown
        }
    }
}

/// The picture as a screen's backdrop: the sky, shaded a little toward the bottom, where the controls and the count
/// are written over the clouds.
struct ShivaBackdrop: View {
    /// The snow: as painted, or with the storm baked in Blender (its atlas held while this shows: the session's).
    enum Storm { case painted, baked }

    var veil = 0.0
    var framesPerSecond = 30
    var storm = Storm.painted
    var state: (() -> MeditationSky.State)?
    @State private var stormAtlas: KailashRenderer.StormAtlas?

    var body: some View {
        ZStack {
            MeditationSky(framesPerSecond: framesPerSecond, state: state, stormAtlas: stormAtlas)
            Color.black.opacity(veil)
        }
        .ignoresSafeArea()
        .allowsHitTesting(false)
        .task(id: storm) {
            if storm == .baked { stormAtlas = await StormAtlasStore.atlas() }
        }
    }
}

/// Shiva's storm atlas (about 65 MB of GPU memory with its colour planes), loaded when a screen asks for it and kept
/// only while one holds it: Shiva's start screen (readying its session) and the session itself. An Aum Namah Shivaya
/// session lets it go.
// TODO: [perf] Try packing the atlas as ASTC: it would take a quarter of the memory or less, but changes how the snow's
// fine flakes look, so judge it against the current bake on a phone before switching.
@MainActor
enum StormAtlasStore {
    private static weak var held: KailashRenderer.StormAtlas?
    private static var loading: Task<KailashRenderer.StormAtlas?, Never>?

    static func atlas() async -> KailashRenderer.StormAtlas? {
        if let held { return held }
        if let loading { return await loading.value }
        guard let device = MeditationSky.renderer?.device,
              let url = Bundle.main.url(forResource: "kailash-storm", withExtension: "png") else { return nil }
        let storm = KailashTuning.current.storm
        let task = Task.detached(priority: .utility) { KailashRenderer.loadStormAtlas(url, storm: storm, on: device) }
        loading = task
        let atlas = await task.value
        loading = nil
        held = atlas
        return atlas
    }
}
