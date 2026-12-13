import MetalKit
import SwiftUI

/// A screen's sky: the painting, drawn each frame from the `KindleLight` that `light` returns (KindleRenderer.swift,
/// Kindle.metal), its foot at `Stage.kindleY` and the session's words at `Stage.sessionWordY`.
struct KindleSky: UIViewRepresentable {
    var playback = Playback.playing
    let light: () -> KindleLight

    /// One renderer, its textures loaded once, for every screen's sky: the start, the session and the end.
    nonisolated static let renderer: KindleRenderer? = {
        guard let device = MTLCreateSystemDefaultDevice(), let library = device.makeDefaultLibrary() else { return nil }
        return KindleRenderer(device: device, library: library) { Bundle.main.url(forResource: $0, withExtension: $1) }
    }()

    func makeCoordinator() -> Coordinator { Coordinator() }

    func makeUIView(context: Context) -> MTKView {
        let view = MTKView(frame: .zero, device: Self.renderer?.device)
        view.colorPixelFormat = KindleRenderer.pixelFormat
        view.clearColor = MTLClearColor(red: 0, green: 0, blue: 0, alpha: 1)
        view.preferredFramesPerSecond = 60
        view.backgroundColor = .black
        view.isUserInteractionEnabled = false
        view.delegate = context.coordinator
        updateUIView(view, context: context)
        return view
    }

    func updateUIView(_ view: MTKView, context: Context) {
        context.coordinator.light = light
        context.coordinator.view = view
        context.coordinator.playback = playback
    }

    final class Coordinator: NSObject, MTKViewDelegate {
        var light: (() -> KindleLight)?
        weak var view: MTKView?
        /// Paused when asked, and always while the app isn't active (no drawing behind the lock screen).
        var playback = Playback.playing { didSet { apply() } }
        private var activity: AppActivity?
        private var frames = FrameSkip<[Float]>()

        override init() {
            super.init()
            activity = AppActivity { [weak self] _ in self?.apply() }
        }

        private func apply() {
            view?.isPaused = playback == .paused || activity?.state == .inactive
            frames.forget()
        }

        /// A new drawable holds nothing yet: its first frame is always drawn.
        func mtkView(_ view: MTKView, drawableSizeWillChange size: CGSize) { frames.forget() }

        func draw(in view: MTKView) {
            guard let renderer = KindleSky.renderer, let light else { return }
            let l = light()
            let fps = l.framesPerSecond
            if view.preferredFramesPerSecond != fps { view.preferredFramesPerSecond = fps }
            // while what it shows hasn't changed (stillness between a word's changes and the rim's glows, the darkness
            // between recitations), the last frame simply stays
            let key = l.frameKey
            guard frames.needsDrawing(key) else { return }
            guard let pass = view.currentRenderPassDescriptor, let drawable = view.currentDrawable,
                  let cmd = renderer.queue.makeCommandBuffer(),
                  let enc = cmd.makeRenderCommandEncoder(descriptor: pass) else { return }   // the next frame tries again
            renderer.encode(enc, l, w: view.drawableSize.width, h: view.drawableSize.height, baseY: Stage.kindleY,
                            titleY: Stage.sessionWordY)
            enc.endEncoding()
            cmd.present(drawable)
            cmd.commit()
            frames.drew(key)                                  // only what was actually sent stands for the screen
        }
    }
}
