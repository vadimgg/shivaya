/// The chants the app offers. A tap on the name at the top of the start screen switches to the other. Shared with the
/// Live Activity's extension, which draws each chant's name, tones and artwork.
enum Chant: String, CaseIterable, Codable {
    case aumNamahShivaya
    case shivaShiva

    /// Its name in carved capitals.
    var latin: String {
        switch self {
        case .aumNamahShivaya: "AUM NAMAH SHIVAYA"
        case .shivaShiva: "SHIVA SHIVA"
        }
    }

    /// Its name in Devanagari, beneath.
    var devanagari: String {
        switch self {
        case .aumNamahShivaya: "ॐ नमः शिवाय"
        case .shivaShiva: "शिव शिव"
        }
    }

    /// Its name on the lock screen.
    var title: String {
        switch self {
        case .aumNamahShivaya: "Aum Namah Shivaya"
        case .shivaShiva: "Shiva Shiva"
        }
    }

    /// The name shared by the lossless loop and its cue file in the bundle.
    var recording: String {
        switch self {
        case .aumNamahShivaya: "chant-loop"
        case .shivaShiva: "shiva-loop"
        }
    }

    static func roundUnit(for count: Int) -> String { count == 1 ? "round" : "rounds" }

    /// The chant a tap on the name switches to.
    var other: Chant {
        switch self {
        case .aumNamahShivaya: .shivaShiva
        case .shivaShiva: .aumNamahShivaya
        }
    }
}
