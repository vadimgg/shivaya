import UIKit

/// Whether the app is active, followed for a sky's MTKView: nothing is drawn behind the lock screen or the app
/// switcher. `onChange` hears each change.
final class AppActivity {
    enum State { case active, inactive }

    private(set) var state: State
    private var observers: [NSObjectProtocol] = []

    init(onChange: @escaping (State) -> Void) {
        state = UIApplication.shared.applicationState == .active ? .active : .inactive
        let center = NotificationCenter.default
        let follow = { [weak self] (state: State) in
            self?.state = state
            onChange(state)
        }
        observers = [
            center.addObserver(forName: UIApplication.willResignActiveNotification, object: nil, queue: .main) { _ in
                follow(.inactive)
            },
            center.addObserver(forName: UIApplication.didBecomeActiveNotification, object: nil, queue: .main) { _ in
                follow(.active)
            },
        ]
    }

    deinit { observers.forEach(NotificationCenter.default.removeObserver) }
}

/// Skips frames that would show what is already on screen. A frame is drawn when its key differs from the last one
/// drawn, or when it has none (every frame differs); the key counts as drawn only once its frame has been sent, and
/// is forgotten when the drawable changes or the app comes back.
struct FrameSkip<Key: Equatable> {
    private var drawn: Key?

    func needsDrawing(_ key: Key?) -> Bool {
        guard let key else { return true }
        return key != drawn
    }

    mutating func drew(_ key: Key?) { drawn = key }

    mutating func forget() { drawn = nil }
}
