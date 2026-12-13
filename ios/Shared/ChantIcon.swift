import SwiftUI

/// A shared template icon. The caller supplies its tint and the enclosing control's accessibility label.
struct ChantIcon: View {
    enum Symbol: String {
        case settings = "ic_settings"
        case chevronLeft = "ic_chevron_left"
        case unfoldMore = "ic_unfold_more"
        case play = "ic_play"
        case pause = "ic_pause"
    }

    let symbol: Symbol
    let size: CGFloat

    init(_ symbol: Symbol, size: CGFloat) {
        self.symbol = symbol
        self.size = size
    }

    var body: some View {
        Image(symbol.rawValue)
            .renderingMode(.template)
            .resizable()
            .scaledToFit()
            .frame(width: size, height: size)
            .accessibilityHidden(true)
    }
}
