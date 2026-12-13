import SwiftUI


/// A new count set on dials, one for each digit. The count's own digits stay where it stood; the dials added before
/// them stand to their left, faint while they are zeros leading the count.
struct DigitDials: View {
    let draft: CountDraft
    let set: (Int, Int) -> Void

    var body: some View {
        HStack(spacing: 0) {
            ForEach(draft.lead..<draft.digits.count, id: \.self, content: dial)
        }
        .overlay(alignment: .leading) {
            HStack(spacing: 0) {
                ForEach(0..<draft.lead, id: \.self, content: dial)
            }
            .fixedSize()
            .alignmentGuide(.leading) { $0[.trailing] }
        }
    }

    private func dial(_ i: Int) -> some View {
        NumberDial(value: draft.digits[i], range: 0..<10, label: Self.placeName(draft.digits.count - i),
                   emphasis: i < draft.firstSignificant ? .leadingZero : .standard,
                   update: .whileTurning) { set(i, $0) }
    }

    private static func placeName(_ place: Int) -> String {
        switch place {
        case 1: "Units"
        case 2: "Tens"
        case 3: "Hundreds"
        default: "Thousands"
        }
    }
}
