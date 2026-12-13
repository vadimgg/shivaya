import SwiftUI

/// The settings choices, drawn in the chant's ink with the current value highlighted.
struct ChoicesPanel<Option: Hashable>: View {
    @Environment(\.ink) private var ink
    @AccessibilityFocusState private var focused: Option?
    let title: String
    let choices: [Option]
    let selection: Option
    let name: (Option) -> String
    let close: () -> Void
    let choose: (Option) -> Void

    var body: some View {
        ViewThatFits(in: .vertical) {
            rows
            ScrollView { rows }
        }
        .background(.black, in: shape)
        .clipShape(shape)
        .overlay { shape.strokeBorder(ink.accent(Tokens.Emphasis.outline), lineWidth: 0.6).allowsHitTesting(false) }
        .accessibilityElement(children: .contain)
        .accessibilityLabel(title)
        .accessibilityAddTraits(.isModal)
        .accessibilityAction(.escape, close)
        .onAppear { focused = selection }
    }

    private var shape: RoundedRectangle { RoundedRectangle(cornerRadius: 12) }

    private var rows: some View {
        VStack(alignment: .leading, spacing: 0) {
            ForEach(choices, id: \.self) { choice in
                Button { choose(choice) } label: {
                    Text(name(choice)).ink(Tokens.Typography.soft)
                        .foregroundStyle(choice == selection ? ink.accent(Tokens.Emphasis.Accent.strong)
                                         : ink.light.opacity(Tokens.Emphasis.Text.soft))
                        .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
                        .padding(.horizontal, 20)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityAddTraits(choice == selection ? .isSelected : [])
                .accessibilityFocused($focused, equals: choice)
            }
        }
        .fixedSize(horizontal: true, vertical: false)
        .padding(.vertical, 6)
    }
}
