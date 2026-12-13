import SwiftUI

private typealias Metrics = Tokens.Layout.Session

/// A choice written in small carved capitals: stillness, the visuals, dimming; the count panel's actions.
struct WordButton: View {
    @Environment(\.ink) private var ink
    @Environment(\.isEnabled) private var isEnabled
    let title: String
    let action: () -> Void
    init(_ title: String, action: @escaping () -> Void) { self.title = title; self.action = action }

    var body: some View {
        Button(action: action) {
            Text(title)
                .ink(Tokens.Typography.words)
                .foregroundStyle(ink.accent(isEnabled ? Tokens.Emphasis.Accent.normal : Tokens.Emphasis.faint))
                .padding(.vertical, Metrics.wordButtonVertical).padding(.horizontal, Metrics.wordButtonHorizontal)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}
