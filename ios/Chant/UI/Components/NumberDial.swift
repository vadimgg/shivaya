import SwiftUI

/// A vertical reel that wraps through a range of numbers. Drag, tap a neighbour, or adjust it with VoiceOver.
struct NumberDial: View {
    enum Emphasis { case standard, leadingZero }
    enum Update { case whileTurning, whenSettled }

    let value: Int
    let range: Range<Int>
    let label: String
    var emphasis: Emphasis = .standard
    var update: Update = .whenSettled
    var format: (Int) -> String = { String($0) }
    let set: (Int) -> Void
    /// Where the reel stands, counting whole turns (so 9 → 0 rolls on rather than back): the range wraps around it.
    @State private var turn: Double?
    @State private var swipe: ReelSwipe?

    private static let leadingZero = Tokens.Emphasis.faint
    private static let reel = Reel(Tokens.Layout.CountPanel.dialReel)

    var body: some View {
        let position = currentPosition
        let base = Int(position.rounded(.down))
        ZStack {
            ForEach(base - 2...base + 3, id: \.self) { slot in
                let offset = Double(slot) - position
                let value = wrapped(slot)
                CountNumeral(format(value), near: max(1 - abs(offset), 0))
                    .scaleEffect(Self.reel.scale(offset))
                    .opacity(Self.reel.opacity(offset) * (emphasis == .leadingZero && abs(offset) < 0.5 ? Self.leadingZero : 1))
                    .offset(y: Self.reel.position(offset))
                    .onTapGesture { if abs(offset) > 0.5 { step(to: Double(slot)) } }
            }
        }
        .frame(height: 2 * Self.reel.nearGap + 70)        // the faint digits within reach of a swipe or a tap
        .contentShape(Rectangle())
        .gesture(Self.reel.drag($swipe, minimumDistance: 4, start: { position },
                                moved: { if update == .whileTurning { select(nearTo: $0) } },
                                ended: { carried in
                                    swipe = nil
                                    step(to: carried.rounded())
                                }))
        .onChange(of: value) {
            guard update == .whenSettled, let turn, wrapped(Int(turn.rounded())) != value, swipe == nil else { return }
            self.turn = nil
        }
        .sensoryFeedback(.selection, trigger: value)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(label)
        .accessibilityValue(format(value))
        .accessibilityAdjustableAction { direction in
            switch direction {
            case .increment: step(to: currentPosition.rounded() + 1)
            case .decrement: step(to: currentPosition.rounded() - 1)
            @unknown default: break
            }
        }
    }

    /// The reel's place: under the finger while it turns, else where it last settled (at first, its digit).
    private var currentPosition: Double {
        let settled = turn ?? Double(value - range.lowerBound)
        guard let swipe else { return settled }
        return swipe.position(on: Self.reel)
    }

    private func step(to position: Double) {
        withAnimation(CountPanelMotion.glide) { turn = position }
        select(nearTo: position)
    }

    private func select(nearTo position: Double) {
        let next = wrapped(Int(position.rounded()))
        if next != value { set(next) }
    }

    private func wrapped(_ slot: Int) -> Int {
        range.lowerBound + (slot % range.count + range.count) % range.count
    }
}
