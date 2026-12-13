import SwiftUI

/// Where things sit on the screen, as fractions of its full height (the theme's, Tokens.Layout). Gaps in points stay
/// with each screen.
enum Stage {
    /// The painting: where the linga's foot sits.
    static let kindleY = Tokens.Layout.Stage.kindleY
    /// The session's word beneath it: its baseline.
    static let sessionWordY = Tokens.Layout.Stage.sessionWordY

    /// The start screen: the chant's name at the top, and the controls the light reaches (their middles).
    enum Setup {
        static let titleY = Tokens.Layout.Setup.titleY
        static let numberY = Tokens.Layout.Setup.numberY
        static let wordsY = Tokens.Layout.Setup.wordsY
        static let beginY = Tokens.Layout.Setup.beginY
    }

    /// The session's notice, when its visuals settle by themselves.
    static let sessionNoticeY = Tokens.Layout.Session.noticeY

    /// The closing screen's count: just above the session's word line beneath the linga; beneath Shiva, on the rock.
    enum Closing {
        static let aumTop = sessionWordY - Tokens.Layout.Closing.aumAboveWord
        static let shivaTop = Tokens.Layout.Closing.shivaTop
    }

    /// Converts a fraction of the full screen height into a y-position inside the safe area.
    static func y(_ fraction: Double, in geo: GeometryProxy) -> CGFloat {
        fullHeight(geo) * fraction - geo.safeAreaInsets.top
    }

    /// The screen's full height, safe areas included.
    static func fullHeight(_ geo: GeometryProxy) -> CGFloat {
        geo.size.height + geo.safeAreaInsets.top + geo.safeAreaInsets.bottom
    }
}
