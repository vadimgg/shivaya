import CoreText
import Foundation

/// The app's typefaces, registered for this process at launch. All under the SIL Open Font License
/// (OFL-*.txt beside them): Cormorant Garamond, Cinzel, Tiro Devanagari Sanskrit.
enum Fonts {
    /// The softer words and plain reading text, in Cormorant Garamond Medium: its strokes hold up at small sizes
    /// on the dark, where the Light cut faded. Cut with lining figures as the default (tools/cormorant_medium.py).
    static let italic = "CormorantGaramond-MediumItalic"
    static let body = "CormorantGaramond-Medium"
    static let text = "CormorantGaramond-Regular"       // the large numbers
    static let title = "CinzelRoman-Regular"            // the mantra's words, in carved Roman capitals
    static let devanagari = "TiroDevaSanskrit-Regular"  // the same words in Devanagari, beneath them

    private static let files = ["CormorantGaramond-MediumItalic", "CormorantGaramond-Medium", "CormorantGaramond-Regular",
                                "Cinzel-Regular", "TiroDevanagariSanskrit-Regular"]

    /// `url(name)` finds a bundled .ttf.
    static func register(_ url: (String) -> URL?) {
        for f in files {
            if let u = url(f) { CTFontManagerRegisterFontsForURL(u as CFURL, .process, nil) }
        }
    }
}
