import SwiftUI

/// An overlay over the start screen that stays while it closes, its lines going one after another, and is let go a
/// moment later (`closingTime`): Settings, the count panel.
protocol ClosingOverlay: Equatable {
    var isClosing: Bool { get }
    /// Let go: nothing is drawn.
    static var gone: Self { get }
    /// From closing until its lines have gone.
    static var closingTime: Double { get }
}

extension View {
    /// Lets `overlay` go once it has closed. Reopening it first changes it, which cancels the wait.
    func lettingGo<Overlay: ClosingOverlay>(_ overlay: Binding<Overlay>) -> some View {
        task(id: overlay.wrappedValue) {
            guard overlay.wrappedValue.isClosing else { return }
            do { try await Task.sleep(for: .seconds(Overlay.closingTime)) } catch { return }
            overlay.wrappedValue = .gone
        }
    }
}
