import SwiftUI

/// The session's running count, with a total when the plan has one.
struct CountLabel: View {
    @Environment(\.ink) private var ink
    let count: Int
    let target: Int?
    let animated: Bool

    var body: some View {
        HStack(alignment: .firstTextBaseline, spacing: Tokens.Layout.Session.countSpacing) {
            Text("\(count)").foregroundStyle(ink.light.opacity(Tokens.Emphasis.Text.bright))
                .contentTransition(.numericText())
                .animation(animated ? .easeInOut(duration: Tokens.Motion.Session.count) : nil, value: count)
            if let target {
                Text("/ \(target)").foregroundStyle(ink.light.opacity(Tokens.Emphasis.Session.countTotal))
            }
        }
        .ink(Tokens.Typography.smallNumber)
    }
}
