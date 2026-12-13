import SwiftUI

/// An overlay's name in the place of the chant's: Settings, the count panel's measure. Carved capitals in the light
/// tone, a header for VoiceOver.
struct ScreenTitle: View {
    @Environment(\.ink) private var ink
    let text: String

    init(_ text: String) { self.text = text }

    var body: some View {
        Text(text)
            .ink(Tokens.Typography.screenTitle)
            .foregroundStyle(ink.light)
            .accessibilityAddTraits(.isHeader)
    }
}
