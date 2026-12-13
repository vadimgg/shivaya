import SwiftUI

/// Edits a local time in minutes after midnight. Each reel submits its value when it settles.
struct ReminderTimeEditor: View {
    let minute: Int
    let set: (Int) -> Void

    var body: some View {
        HStack(spacing: 10) {
            NumberDial(value: minute / 60, range: 0..<24, label: "Hour", format: Self.twoDigits) {
                set($0 * 60 + minute % 60)
            }
            CountNumeral(":", near: 1)
                .accessibilityHidden(true)
            NumberDial(value: minute % 60, range: 0..<60, label: "Minute", format: Self.twoDigits) {
                set((minute / 60) * 60 + $0)
            }
        }
        .frame(maxWidth: .infinity)
        .clipped()
        .accessibilityElement(children: .contain)
        .accessibilityLabel("24-hour time")
    }

    static func display(_ minute: Int) -> String {
        "\(twoDigits(minute / 60)):\(twoDigits(minute % 60))"
    }

    private static func twoDigits(_ value: Int) -> String {
        value.formatted(.number.precision(.integerLength(2)))
    }
}
