import Foundation

/// The start screen's count panel, opened by a tap on the chosen count. The count stays where it stood, the start
/// screen's lines give way as they do for Settings (the picture faint beneath the same veil), the measure's name and
/// estimate gather in the title's place, and the other counts unfold above and below the chosen one, a reel that turns
/// under the finger, choosing as it goes. Its actions take the chosen count off the list, or turn digits into dials to
/// set a count: a new one, or (a tap on the chosen count) a change to it. It is closed; open; setting a count on dials;
/// or closing, its lines folding back before SetupView lets it go.
enum CountPanel: ClosingOverlay {
    case closed
    case open
    case setting(CountDraft)
    case closing

    /// Shown (open, or setting a count), rather than closed or going.
    var isShown: Bool {
        switch self {
        case .open, .setting: true
        case .closed, .closing: false
        }
    }

    var isClosing: Bool { self == .closing }
    static let gone = CountPanel.closed
    static let closingTime = CountPanelMotion.closed

    /// A step back: from the dials to the list, from the list to closing.
    mutating func back() {
        switch self {
        case .setting: self = .open
        case .open: self = .closing
        case .closed, .closing: break
        }
    }
}

/// A count being set on dials, one for each digit, the most significant first: a new count, or a change to one
/// offered already. The first `lead` dials stand to the left of where the count it began from stood, so that count's
/// own digits stay in place.
struct CountDraft: Equatable {
    /// What the count on the dials is for: adding a count, or putting it in place of `count`.
    enum Purpose: Equatable {
        case adding
        case changing(Int)
    }

    private(set) var digits: [Int]
    let lead: Int
    let purpose: Purpose

    /// Begins at `count`, with dials for `places` digits.
    init(from count: Int, places: Int, for purpose: Purpose) {
        let own = String(count).compactMap(\.wholeNumberValue)
        lead = max(places - own.count, 0)
        digits = Array(repeating: 0, count: lead) + own
        self.purpose = purpose
    }

    var value: Int { digits.reduce(0) { $0 * 10 + $1 } }

    /// The first dial that isn't a leading zero (the last, when all are zeros).
    var firstSignificant: Int { digits.firstIndex { $0 != 0 } ?? digits.count - 1 }

    /// Sets dial `dial` to `digit` (0 … 9).
    mutating func set(_ dial: Int, to digit: Int) {
        digits[dial] = (digit % 10 + 10) % 10
    }
}
