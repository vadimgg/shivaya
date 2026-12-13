import SwiftUI

/// A value chosen by swiping: the chosen one large in the middle, its neighbours small and faint beside it,
/// following the finger and settling on the nearest; a tap on a neighbour chooses it, and a tap on the chosen one asks
/// for more (`onTapChosen`: the count panel). `lit`: a landing's light passing through the chosen one. It reports
/// where the chosen one stands (`ChosenValueBounds`), so the panel can take it over in place.
struct ValueWheel<Value: Equatable>: View {
    /// Where the chosen value is shown: in the wheel, or handed over to a panel drawn in its place, when the wheel
    /// shows nothing (the chosen one at once, so the hand-over can't be seen; its neighbours fading).
    enum Focus { case wheel, panel }

    let values: [Value]
    @Binding var selection: Value
    let accessibilityName: String
    var lit = Lit()
    var focus = Focus.wheel
    var onTapChosen: (() -> Void)?
    let label: (Value) -> String
    @State private var drag: CGFloat = 0
    /// Its values turn along it as the count panel's do on theirs (Reel), side to side.
    private let reel = Reel(Tokens.Layout.Setup.wheelReel)

    var body: some View {
        let index = values.firstIndex(of: selection) ?? 0
        ZStack {
            ForEach(Array(values.enumerated()), id: \.offset) { i, v in
                let offset = Double(i - index) + reel.places(drag)  // places from the middle
                let near = 1 - min(abs(offset), 1)                       // the chosen one takes the light
                let chosen = i == index
                CountNumeral(label(v), lit: lit, near: near)
                    .anchorPreference(key: ChosenValueBounds.self, value: .bounds) { chosen ? $0 : nil }
                    .scaleEffect(reel.scale(offset))
                    .opacity(focus == .panel || abs(offset) > 1.7 ? 0 : reel.opacity(offset))
                    .animation(chosen ? nil : .easeOut(duration: Tokens.Motion.Setup.wheelFocus), value: focus)
                    .offset(x: reel.position(offset))
                    .onTapGesture { chosen ? onTapChosen?() : choose(i) }
            }
        }
        .frame(height: Tokens.Layout.Setup.wheelHeight)
        .frame(maxWidth: .infinity)
        .contentShape(Rectangle())
        .gesture(
            DragGesture(minimumDistance: 6)
                .onChanged { drag = $0.translation.width }
                .onEnded { e in
                    let steps = Int((-reel.places(e.predictedEndTranslation.width)).rounded())
                    choose(index + max(-3, min(3, steps)))
                }
        )
        .padding(.vertical, 60)                                   // room for the glow, above and below
        .mask(LinearGradient(colors: [.clear, .black, .black, .clear], startPoint: .leading, endPoint: .trailing))
        .padding(.vertical, -60)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(accessibilityName)
        .accessibilityValue(label(values[index]))
        .accessibilityAdjustableAction { direction in
            switch direction {
            case .increment: choose(index + 1)
            case .decrement: choose(index - 1)
            @unknown default: break
            }
        }
        .accessibilityAction(named: "Edit the counts") { onTapChosen?() }
    }

    private func choose(_ i: Int) {
        let i = max(0, min(values.count - 1, i))
        withAnimation(.spring(duration: Tokens.Motion.Setup.wheelGlide, bounce: Tokens.Motion.Setup.wheelBounce)) {
            selection = values[i]
            drag = 0
        }
    }
}

/// Where a ValueWheel's chosen value stands, for a panel that takes it over in place.
struct ChosenValueBounds: PreferenceKey {
    static let defaultValue: Anchor<CGRect>? = nil
    static func reduce(value: inout Anchor<CGRect>?, nextValue: () -> Anchor<CGRect>?) { value = value ?? nextValue() }
}
