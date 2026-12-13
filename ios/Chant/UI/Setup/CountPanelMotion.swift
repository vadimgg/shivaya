import SwiftUI

private typealias Time = Tokens.Motion.CountPanel

/// How the count panel comes and goes. Opening, the other counts unfold from the chosen one (the nearest first) and
/// the buttons come out to either side; closing runs back, quicker, the farthest counts first. With Reduce Motion,
/// only fades. (The start screen's lines, the veil and the panel's name move as they do for Settings: SettingsMotion.)
enum CountPanelMotion {
    /// After closing, until the panel has gone and the wheel shows its count again.
    static let closed = Time.closed
    /// A count gliding into the middle, or the list closing up after one is taken off.
    static let glide = Animation.spring(duration: Time.glide, bounce: Time.glideBounce)
    /// The chosen count turning into dials, or back.
    static let dials = Animation.easeInOut(duration: Time.dials)

    /// The count `order` places from the chosen one.
    static func row(order: Int, unfolding: Bool, reduceMotion: Bool) -> Animation {
        if reduceMotion { return .easeInOut(duration: Tokens.Motion.reducedFade) }
        return unfolding
            ? .spring(duration: Time.unfold, bounce: Time.unfoldBounce)
                .delay(Time.unfoldDelay + Time.unfoldStagger * Double(order))
            : .easeIn(duration: Time.fold).delay(Time.foldStagger * Double(max(8 - order, 0)))
    }

    static func buttons(showing: Bool, reduceMotion: Bool) -> Animation {
        if reduceMotion { return .easeInOut(duration: Tokens.Motion.reducedFade) }
        return showing ? .easeOut(duration: Time.buttonsShowing).delay(Time.buttonsShowingDelay)
                       : .easeIn(duration: Time.buttonsHiding)
    }
}
