import CoreText
import SwiftUI

/// The tones a screen's lettering takes (InkPalette), read as `@Environment(\.ink)`. Each screen sets its chant's:
/// the start screen eases them from one chant's to the other's as the chant changes, the session takes its run's.
private struct InkKey: EnvironmentKey {
    static let defaultValue = InkPalette.of(.aumNamahShivaya)
}

extension EnvironmentValues {
    var ink: InkPalette {
        get { self[InkKey.self] }
        set { self[InkKey.self] = newValue }
    }
}

/// The app's lettering outside the painting: carved capitals (Cinzel), Devanagari (Tiro), and Cormorant Garamond for
/// the numbers and the softer words. Its tones come from the environment (`ink`); its text styles, named by role, from
/// the theme (Tokens.Typography): set one with `.ink(_:)`.
enum Ink {
    /// A text style's font (its tracking: `.ink(_:)`).
    static func font(_ style: TextStyle) -> Font {
        switch style.face {
        case .caps: caps(style.size)
        case .number: text(style.size)
        case .body: body(style.size)
        case .italic: italic(style.size)
        case .devanagari: devanagari(style.size)
        case .system: .system(size: style.size)
        case .serif: .system(size: style.size, design: .serif)
        case .serifItalic: .system(size: style.size, design: .serif).italic()
        case .serifLight: .system(size: style.size, weight: .light, design: .serif)
        }
    }

    /// Small carved capitals: labels, the mode, the buttons. Keep them at 12 pt or more: Cinzel's capitals are
    /// small for their size, and below that the tracked words stop reading as words.
    static func caps(_ size: CGFloat) -> Font { .custom(Fonts.title, size: size) }
    /// Numbers: Cormorant's lining figures, of even width (its old-style "1" reads as an "I"). The large ones in its
    /// Regular; small ones (under 36 pt) in Medium, whose hairlines don't vanish at that size. Made once for each size:
    /// the start screen's wheel asks for them on every frame.
    static func text(_ size: CGFloat) -> Font { numberFonts.font(size) }
    private static let numberFonts = NumberFonts()
    /// Plain words that must read at a glance: the settings' rows.
    static func body(_ size: CGFloat) -> Font { .custom(Fonts.body, size: size) }
    /// The softer words: the estimate, the time left, captions.
    static func italic(_ size: CGFloat) -> Font { .custom(Fonts.italic, size: size) }
    static func devanagari(_ size: CGFloat) -> Font { .custom(Fonts.devanagari, size: size) }
}

extension Text {
    /// Sets a text style: its font, and its tracking when it has one.
    func ink(_ style: TextStyle) -> Text {
        let text = font(Ink.font(style))
        return style.tracking == 0 ? text : text.tracking(style.tracking)
    }
}

extension View {
    /// Sets a text style on everything within: its font, and its tracking when it has one.
    func ink(_ style: TextStyle) -> some View { modifier(InkStyle(style: style)) }
}

private struct InkStyle: ViewModifier {
    let style: TextStyle

    func body(content: Content) -> some View {
        if style.tracking == 0 {
            content.font(Ink.font(style))
        } else {
            content.font(Ink.font(style)).tracking(style.tracking)
        }
    }
}

/// Cormorant's number fonts (Ink.text), each size built once.
private final class NumberFonts: @unchecked Sendable {
    private let lock = NSLock()
    private var made: [CGFloat: Font] = [:]

    func font(_ size: CGFloat) -> Font {
        lock.lock()
        defer { lock.unlock() }
        if let font = made[size] { return font }
        let font = Self.make(size)
        made[size] = font
        return font
    }

    private static func make(_ size: CGFloat) -> Font {
        let features: [[CFString: Int]] = [
            [kCTFontFeatureTypeIdentifierKey: kNumberCaseType, kCTFontFeatureSelectorIdentifierKey: kUpperCaseNumbersSelector],
            [kCTFontFeatureTypeIdentifierKey: kNumberSpacingType, kCTFontFeatureSelectorIdentifierKey: kMonospacedNumbersSelector],
        ]
        let name = size < 36 ? Fonts.body : Fonts.text
        let attributes: [CFString: Any] = [kCTFontNameAttribute: name, kCTFontFeatureSettingsAttribute: features]
        return Font(CTFontCreateWithFontDescriptor(CTFontDescriptorCreateWithAttributes(attributes as CFDictionary), size, nil))
    }
}

/// A length of time in words: "under a minute", "25 min", "1 h 40 min".
func formatMinutes(_ seconds: Double) -> String {
    let m = Int((seconds / 60).rounded())
    if m < 1 { return "under a minute" }
    if m < 60 { return "\(m) min" }
    let h = m / 60, r = m % 60
    return r == 0 ? "\(h) h" : "\(h) h \(r) min"
}
