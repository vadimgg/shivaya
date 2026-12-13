import SwiftUI

/// A reel of values, as a slot machine's: the value at the reel's position stands large in the middle, the others
/// smaller and fainter the farther they are. Offsets are in places: 0.4 is a value 40% of the way to the next place
/// (below on the count panel's reel and its dials, to the right on the start screen's wheel). Its shape is the theme's
/// (Tokens.Layout: `wheelReel`, `reel`, `dialReel`), so the wheel and the panel turn alike.
struct Reel {
    /// From the middle to the next place, and between the places beyond.
    let nearGap: CGFloat
    let gap: CGFloat
    /// The next value's size against the middle one's; each place beyond, `shrinking` smaller, to 0.8 of it.
    let smaller: CGFloat
    let shrinking: CGFloat
    /// The next value's brightness, how much each place beyond loses, and the least it keeps.
    let near: Double
    let fading: Double
    let least: Double

    init(_ shape: ReelShape) {
        nearGap = shape.nearGap
        gap = shape.gap
        smaller = shape.smaller
        shrinking = shape.shrinking
        near = shape.near
        fading = shape.fading
        least = shape.least
    }

    /// Where a value `offset` places from the middle stands, along the reel (pt; negative above, or to the left).
    func position(_ offset: Double) -> CGFloat {
        let d = CGFloat(abs(offset))
        let distance = d <= 1 ? nearGap * d : nearGap + gap * (d - 1)
        return offset < 0 ? -distance : distance
    }

    /// How many places a value moves for its centre to travel `distance` pt from the middle (`position` turned
    /// around).
    func places(_ distance: CGFloat) -> Double {
        let d = abs(distance)
        let places = d <= nearGap ? d / nearGap : 1 + (d - nearGap) / gap
        return Double(distance < 0 ? -places : places)
    }

    func scale(_ offset: Double) -> CGFloat {
        let d = CGFloat(abs(offset))
        return d <= 1 ? 1 - (1 - smaller) * d : max(smaller - shrinking * (d - 1), smaller * 0.8)
    }

    func opacity(_ offset: Double) -> Double {
        let d = abs(offset)
        return d <= 1 ? 1 - (1 - near) * d : max(near - fading * (d - 1), least)
    }
}

/// A swipe along a reel: where the reel stood as the finger came down (places), and how far the finger has gone since.
struct ReelSwipe: Equatable {
    let from: Double
    var distance: CGFloat = 0

    /// Where the reel stands under the finger (places).
    func position(on reel: Reel) -> Double { from - reel.places(distance) }
}

extension Reel {
    /// The drag that turns a vertical reel (the count panel's, its dials): it follows the finger in `swipe`, begun
    /// where `start` says the reel stands (or not at all, while `start` gives nil), and reports the place under the
    /// finger as it goes (`moved`) and, on letting go, where the swipe's momentum carries it (`ended`; the caller
    /// settles the reel and ends the swipe).
    func drag(_ swipe: Binding<ReelSwipe?>, minimumDistance: CGFloat, start: @escaping () -> Double?,
              moved: @escaping (Double) -> Void, ended: @escaping (Double) -> Void) -> some Gesture {
        DragGesture(minimumDistance: minimumDistance)
            .onChanged { drag in
                if swipe.wrappedValue == nil {
                    guard let from = start() else { return }
                    swipe.wrappedValue = ReelSwipe(from: from)
                }
                swipe.wrappedValue?.distance = drag.translation.height
                if let current = swipe.wrappedValue { moved(current.position(on: self)) }
            }
            .onEnded { drag in
                guard let current = swipe.wrappedValue else { return }
                ended(current.from - places(drag.predictedEndTranslation.height))
            }
    }
}
