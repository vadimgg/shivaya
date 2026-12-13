import SwiftUI

/// The three screens, cross-fading slowly into one another: the start, the session, the end.
struct RootView: View {
    let session: ChantSession
    let kailash: KailashChoreography

    var body: some View {
        ZStack {
            Color.black.ignoresSafeArea()
            switch session.screen {
            case .setup:
                SetupView(session: session).transition(.opacity)
            case let .chanting(run):
                SessionView(session: session, run: run, kailash: kailash)
                    .environment(\.ink, .of(run.chant))
                    .transition(.opacity)
            case let .closing(result):
                ClosingView(result: result, kailash: kailash, afterChant: session.preferences.afterChant,
                            returnHome: session.returnHome).transition(.opacity)
            }
        }
        .animation(session.preferences.visuals == .off ? nil : .easeInOut(duration: Tokens.Motion.screenFade),
                   value: session.screen.kind)
        .alert("Playback Error", isPresented: Binding(
            get: { session.playbackFailure != nil },
            set: { if !$0 { session.playbackFailure = nil } }
        )) {
            Button("OK", role: .cancel) {}
        } message: {
            Text(session.playbackFailure?.message ?? "")
        }
        #if DEBUG
        .task { session.debugAutostart() }
        #endif
    }
}
