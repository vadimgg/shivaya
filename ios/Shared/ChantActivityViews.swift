import AppIntents
import SwiftUI

private typealias Style = Tokens.Typography.LiveActivity
private typealias Metrics = Tokens.Layout.LiveActivity

// The Live Activity's views, shared by the extension (ChantLiveActivityWidget.swift, which iOS draws on the lock screen
// and in the Dynamic Island) and the app's debug preview of them (ActivityPreview.swift, `-activityPreview`), so the
// design can be looked at where the Simulator can't render widgets.

/// The lock screen's card: artwork, the name, the time and the rounds, pause / resume, and the progress beneath.
struct ChantActivityCard: View {
    let attributes: ChantActivityAttributes
    let state: ChantActivityAttributes.ContentState

    var body: some View {
        let look = ChantActivityLook(attributes)
        VStack(spacing: Metrics.cardSpacing) {
            HStack(spacing: Metrics.cardRowSpacing) {
                ChantActivityArtwork(look: look, size: Metrics.cardArtwork)
                VStack(alignment: .leading, spacing: Metrics.cardTextSpacing) {
                    look.text(attributes.chant.latin, Style.name)
                        .foregroundStyle(look.light.opacity(Tokens.Emphasis.Text.bright))
                        .lineLimit(1).minimumScaleFactor(0.8)
                    HStack(alignment: .firstTextBaseline, spacing: Metrics.cardTimeSpacing) {
                        ChantActivityTime(state: state, look: look, style: Style.cardTime)
                        look.text(state.timeLabel, Style.timeLabel)
                            .foregroundStyle(look.light.opacity(Tokens.Emphasis.Text.soft))
                    }
                    look.text(state.roundsLine(attributes), Style.rounds)
                        .foregroundStyle(look.light.opacity(Tokens.Emphasis.Text.soft))
                }
                Spacer(minLength: 4)
                if let action = state.phase.action {
                    ChantActivityToggle(look: look, action: action, run: attributes.run, size: Metrics.cardToggle)
                }
            }
            if state.showsProgress {
                ChantActivityProgress(state: state, look: look, shape: .line)
            }
        }
        .padding(.horizontal, Metrics.cardHorizontal)
        .padding(.vertical, Metrics.cardVertical)
    }
}

/// The expanded Dynamic Island's middle (beneath the camera) and bottom.
struct ChantActivityIslandCenter: View {
    let attributes: ChantActivityAttributes

    var body: some View {
        let look = ChantActivityLook(attributes)
        VStack(spacing: Metrics.islandSpacing) {
            look.text(attributes.chant.latin, Style.name).foregroundStyle(look.light)
            look.text(attributes.chant.devanagari, Style.devanagari)
                .foregroundStyle(look.accent.opacity(Tokens.Emphasis.Accent.normal))
        }
        .lineLimit(1).minimumScaleFactor(0.8)
    }
}

struct ChantActivityIslandBottom: View {
    let attributes: ChantActivityAttributes
    let state: ChantActivityAttributes.ContentState

    var body: some View {
        let look = ChantActivityLook(attributes)
        VStack(spacing: Metrics.islandBottomSpacing) {
            HStack(alignment: .firstTextBaseline) {
                ChantActivityTime(state: state, look: look, style: Style.islandTime)
                look.text(state.timeLabel, Style.timeLabel)
                    .foregroundStyle(look.light.opacity(Tokens.Emphasis.Text.soft))
                Spacer(minLength: 8)
                look.text(state.roundsLine(attributes, .short), Style.rounds)
                    .foregroundStyle(look.light.opacity(Tokens.Emphasis.Text.soft))
            }
            if state.showsProgress {
                ChantActivityProgress(state: state, look: look, shape: .line)
            }
        }
        .padding(.horizontal, Metrics.islandBottomHorizontal)
    }
}

/// The compact Dynamic Island: the chant's sign beside the camera, the time on its other side (paused: the symbol).
struct ChantActivityCompactLeading: View {
    let attributes: ChantActivityAttributes

    var body: some View {
        let look = ChantActivityLook(attributes)
        Text(look.glyph).font(.system(size: look.glyphSize, weight: .medium)).foregroundStyle(look.accent)
            .padding(.leading, 2)
    }
}

struct ChantActivityCompactTrailing: View {
    let attributes: ChantActivityAttributes
    let state: ChantActivityAttributes.ContentState

    var body: some View {
        let look = ChantActivityLook(attributes)
        if case .paused = state.phase {
            ChantIcon(.pause, size: 15).foregroundStyle(look.accent)
                .accessibilityHidden(false).accessibilityLabel("Paused")
        } else {
            ChantActivityTime(state: state, look: look, style: Style.compactTime)
                .frame(maxWidth: 52).multilineTextAlignment(.trailing)
        }
    }
}

/// The minimal Dynamic Island (when another activity shares it): a ring filling as the session goes, the sign within.
struct ChantActivityMinimal: View {
    let attributes: ChantActivityAttributes
    let state: ChantActivityAttributes.ContentState

    var body: some View {
        let look = ChantActivityLook(attributes)
        ZStack {
            ChantActivityProgress(state: state, look: look, shape: .ring)
            Text(look.glyph).font(.system(size: look.glyphSize * 0.6, weight: .medium)).foregroundStyle(look.accent)
        }
    }
}

/// The time: left, counting down; chanted, counting up, when it plays until stopped; still while paused; in meditation,
/// counting up, after the chant; the chant's length once it is done.
struct ChantActivityTime: View {
    let state: ChantActivityAttributes.ContentState
    let look: ChantActivityLook
    let style: TextStyle

    var body: some View {
        Group {
            switch state.phase {
            case .chanting(let start, let end?):
                Text(timerInterval: start...max(end, start), countsDown: true)
            case .chanting(let start, nil):
                Text(timerInterval: start...Date.distantFuture, countsDown: false)
            case .paused(let clock, _):
                Text(Self.clock(clock))
            case .meditating(let since):
                Text(timerInterval: since...Date.distantFuture, countsDown: false)
            case .complete(let length):
                Text(Self.clock(length))
            }
        }
        .font(look.font(style))
        .monospacedDigit()
        .foregroundStyle(LinearGradient(colors: [look.light, look.accent], startPoint: .top, endPoint: .bottom))
        .lineLimit(1)
    }

    /// "28:14", "1:04:12".
    static func clock(_ seconds: TimeInterval) -> String {
        let s = Int(max(seconds, 0).rounded())
        let h = s / 3600, m = s % 3600 / 60, r = s % 60
        return h > 0 ? String(format: "%d:%02d:%02d", h, m, r) : String(format: "%d:%02d", m, r)
    }
}

/// How far the session has gone, filling on its own: a fine line, or a ring.
struct ChantActivityProgress: View {
    enum Shape { case line, ring }

    let state: ChantActivityAttributes.ContentState
    let look: ChantActivityLook
    let shape: Shape

    var body: some View {
        Group {
            switch state.phase {
            case .chanting(let start, let end?) where end > start:
                ProgressView(timerInterval: start...end, countsDown: false) { EmptyView() } currentValueLabel: { EmptyView() }
            case .paused(let clock, let length?) where length > 0:
                ProgressView(value: min(max(1 - clock / length, 0), 1))
            default:
                ProgressView(value: 1)
            }
        }
        .modifier(ProgressStyle(shape: shape))
        .tint(look.accent)
        .labelsHidden()
    }

    private struct ProgressStyle: ViewModifier {
        let shape: Shape
        func body(content: Content) -> some View {
            switch shape {
            case .line: content.progressViewStyle(.linear)
            case .ring: content.progressViewStyle(.circular)
            }
        }
    }
}

struct ChantActivityArtwork: View {
    let look: ChantActivityLook
    let size: CGFloat

    var body: some View {
        Image(look.art).resizable().scaledToFill()
            .frame(width: size, height: size)
            .clipShape(RoundedRectangle(cornerRadius: size * 0.24, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: size * 0.24, style: .continuous)
                .stroke(look.accent.opacity(Tokens.Emphasis.outline), lineWidth: 0.6))
    }
}

/// Pause / resume, in the app's own manner: a circle of light with its symbol (CircleOfLight, as the session's). It sends
/// the action it shows, for its own session.
struct ChantActivityToggle: View {
    let look: ChantActivityLook
    let action: ChantPlaybackAction
    let run: String
    let size: CGFloat

    var body: some View {
        Button(intent: ChantPlaybackIntent(action, run: run)) {
            CircleOfLight(symbol: action == .resume ? .play : .pause, size: size, accent: look.accent,
                          look: .liveActivity)
        }
        .buttonStyle(.plain)
        .accessibilityLabel(action == .resume ? "Resume" : "Pause")
    }
}

/// Each chant's tones (the app's InkPalette), artwork and sign.
struct ChantActivityLook {
    let accent: Color, light: Color, art: String, glyph: String, glyphSize: CGFloat

    init(_ attributes: ChantActivityAttributes) {
        let palette = InkPalette.of(attributes.chant)
        accent = palette.accent
        light = palette.light
        switch attributes.chant {
        case .aumNamahShivaya: art = "aum-art"; glyph = "ॐ"; glyphSize = 17
        case .shivaShiva: art = "shiva-art"; glyph = "शिव"; glyphSize = 13
        }
    }

    /// A text style's font (Tokens.Typography.LiveActivity): the app's carved capitals (Cinzel: the app registers it;
    /// the extension lists it in UIAppFonts), or the system's faces. (The app's other faces, which the Live Activity
    /// doesn't use, by name.)
    func font(_ style: TextStyle) -> Font {
        switch style.face {
        case .caps: .custom(Fonts.title, size: style.size)
        case .system: .system(size: style.size)
        case .serif: .system(size: style.size, design: .serif)
        case .serifItalic: .system(size: style.size, design: .serif).italic()
        case .serifLight: .system(size: style.size, weight: .light, design: .serif)
        case .number: .custom(Fonts.text, size: style.size)
        case .body: .custom(Fonts.body, size: style.size)
        case .italic: .custom(Fonts.italic, size: style.size)
        case .devanagari: .custom(Fonts.devanagari, size: style.size)
        }
    }

    /// Words in a text style: its font, and its tracking when it has one.
    func text(_ words: String, _ style: TextStyle) -> Text {
        let text = Text(words).font(font(style))
        return style.tracking == 0 ? text : text.tracking(style.tracking)
    }
}

extension ChantActivityAttributes.ContentState.Phase {
    /// What its button does: pause while the chant plays, resume while paused; nothing once it is over.
    var action: ChantPlaybackAction? {
        switch self {
        case .chanting: .pause
        case .paused: .resume
        case .meditating, .complete: nil
        }
    }
}

extension ChantActivityAttributes.ContentState {
    /// The word beside the time.
    var timeLabel: String {
        switch phase {
        case .chanting(_, let end): end == nil ? "chanting" : "left"
        case .paused: "paused"
        case .meditating: "in meditation"
        case .complete: "chanted"
        }
    }

    /// A line of progress while a session with an end plays or is paused.
    var showsProgress: Bool {
        switch phase {
        case .chanting(_, let end): end != nil
        case .paused(_, let length): length != nil
        case .meditating, .complete: false
        }
    }

    /// How much a line says: in full, or in the fewest characters (the compact Dynamic Island).
    enum Wording { case full, short }

    /// "27 of 108 rounds" ("27 / 108" short), "27 rounds" when it plays until stopped; once done, "108 rounds · Shanti".
    func roundsLine(_ attributes: ChantActivityAttributes, _ wording: Wording = .full) -> String {
        let unit = Chant.roundUnit(for:)
        switch phase {
        case .meditating, .complete:
            return "\(count) \(unit(count)) · Shanti"
        case .chanting, .paused:
            guard let total = attributes.total else { return "\(count) \(unit(count))" }
            switch wording {
            case .full: return "\(count) of \(total) \(unit(total))"
            case .short: return "\(count) / \(total)"
            }
        }
    }
}
