import SwiftUI

@main
struct ChantApp: App {
    private let session: ChantSession
    private let kailash: KailashChoreography

    init() {
        Fonts.register { Bundle.main.url(forResource: $0, withExtension: "ttf") }
        let session = ChantSession()
        self.session = session
        kailash = KailashChoreography(timeline: session.timeline(for: .shivaShiva), tuning: .current)
    }

    var body: some Scene {
        WindowGroup {
            #if DEBUG
            if DebugLaunch.current.has(.activityPreview) {          // debug: the Live Activity's design
                ActivityPreview()
            } else {
                root
            }
            #else
            root
            #endif
        }
    }

    private var root: some View {
        RootView(session: session, kailash: kailash)
            .preferredColorScheme(.dark)
            .statusBarHidden()
            .persistentSystemOverlays(.hidden)
    }
}
