import SwiftUI

/// The capsule buttons' look (Begin, Return, End & Return): carved capitals in a fine outline.
struct CapsuleButtonStyle: ViewModifier {
    let textStyle: TextStyle
    let verticalPadding: CGFloat
    let horizontalPadding: CGFloat
    let tint: Color
    let outline: Color
    let lineWidth: CGFloat
    var fill: Color = .clear

    func text(_ title: LocalizedStringKey) -> Text {
        Text(title).ink(textStyle)
    }

    func body(content: Content) -> some View {
        content
            .foregroundStyle(tint)
            .padding(.vertical, verticalPadding)
            .padding(.horizontal, horizontalPadding)
            .background(fill, in: Capsule())
            .overlay(Capsule().stroke(outline, lineWidth: lineWidth))
            .frame(minWidth: 44, minHeight: 44)
            .contentShape(.interaction, Capsule())
    }
}
