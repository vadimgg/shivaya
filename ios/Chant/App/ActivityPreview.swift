#if DEBUG
import SwiftUI

/// Debug (`-activityPreview`): the Live Activity's own views (Shared/ChantActivityViews.swift) in stand-ins for the
/// system's frames: the expanded Dynamic Island, the compact one and the minimal one, then lock-screen cards in their
/// states. The Simulator on this Mac can't render widgets (its widget host drops every extension's connection), so this
/// previews the layout. Run the app on a device to check the system Live Activity.
struct ActivityPreview: View {
    private let now = Date()
    private var aum: ChantActivityAttributes {
        .init(chant: .aumNamahShivaya, run: "preview-aum", total: 108)
    }
    private var shiva: ChantActivityAttributes {
        .init(chant: .shivaShiva, run: "preview-shiva", total: 54)
    }
    private var chanting: ChantActivityAttributes.ContentState {
        .init(phase: .chanting(start: now.addingTimeInterval(-470), end: now.addingTimeInterval(1694)), count: 27)
    }
    private var paused: ChantActivityAttributes.ContentState {
        .init(phase: .paused(clock: 783, length: 1008), count: 12)
    }
    private var meditating: ChantActivityAttributes.ContentState {
        .init(phase: .meditating(since: now.addingTimeInterval(-192)), count: 108)
    }

    var body: some View {
        ZStack(alignment: .top) {
            LinearGradient(colors: [Color(red: 0.05, green: 0.09, blue: 0.2), Color(red: 0.02, green: 0.03, blue: 0.08)],
                           startPoint: .top, endPoint: .bottom)
                .ignoresSafeArea()
            VStack(spacing: 14) {
                expanded(aum, chanting)
                HStack(spacing: 14) {
                    compact(aum, chanting)
                    minimal(aum, chanting)
                }
                compact(shiva, paused)
                card(aum, chanting)
                card(shiva, paused)
                card(aum, meditating)
            }
            .padding(.top, 11)
        }
        .preferredColorScheme(.dark)
        .statusBarHidden()
    }

    /// The expanded island: leading and trailing beside the camera, the middle beneath it, the bottom across.
    private func expanded(_ a: ChantActivityAttributes, _ s: ChantActivityAttributes.ContentState) -> some View {
        let look = ChantActivityLook(a)
        return VStack(spacing: 8) {
            HStack(alignment: .top) {
                ChantActivityArtwork(look: look, size: 52).padding(.leading, 4)
                Spacer()
                ChantActivityIslandCenter(attributes: a).padding(.top, 40)
                Spacer()
                if let action = s.phase.action {
                    ChantActivityToggle(look: look, action: action, run: a.run, size: 44).padding(.trailing, 4)
                }
            }
            ChantActivityIslandBottom(attributes: a, state: s)
        }
        .padding(.horizontal, 14).padding(.top, 14).padding(.bottom, 16)
        .frame(width: 374)
        .background(RoundedRectangle(cornerRadius: 44, style: .continuous).fill(.black))
    }

    /// The compact island: the sign and the time either side of the camera.
    private func compact(_ a: ChantActivityAttributes, _ s: ChantActivityAttributes.ContentState) -> some View {
        HStack {
            ChantActivityCompactLeading(attributes: a)
            Spacer(minLength: 126)
            ChantActivityCompactTrailing(attributes: a, state: s)
        }
        .padding(.horizontal, 12)
        .frame(width: 250, height: 37)
        .background(Capsule().fill(.black))
    }

    /// The minimal island. In an app a circular ProgressView is a spinner (in a Live Activity, a ring filling as the
    /// session goes), so the ring is drawn here as it would stand now.
    private func minimal(_ a: ChantActivityAttributes, _ s: ChantActivityAttributes.ContentState) -> some View {
        let look = ChantActivityLook(a)
        let done = if case .chanting(let start, let end?) = s.phase {
            now.timeIntervalSince(start) / end.timeIntervalSince(start)
        } else {
            1.0
        }
        return ZStack {
            Circle().stroke(look.accent.opacity(0.25), lineWidth: 3)
            Circle().trim(from: 0, to: done).stroke(look.accent, style: StrokeStyle(lineWidth: 3, lineCap: .round))
                .rotationEffect(.degrees(-90))
            Text(look.glyph).font(.system(size: look.glyphSize * 0.6, weight: .medium)).foregroundStyle(look.accent)
        }
        .frame(width: 25, height: 25)
        .frame(width: 37, height: 37)
        .background(Circle().fill(.black))
    }

    /// A lock screen card on the wallpaper's blur, as iOS lays it.
    private func card(_ a: ChantActivityAttributes, _ s: ChantActivityAttributes.ContentState) -> some View {
        ChantActivityCard(attributes: a, state: s)
            .frame(width: 374)
            .background(RoundedRectangle(cornerRadius: 24, style: .continuous).fill(.ultraThinMaterial))
            .background(RoundedRectangle(cornerRadius: 24, style: .continuous)
                .fill(Color.black.opacity(Tokens.Color.Veil.liveActivity)))
            .clipShape(RoundedRectangle(cornerRadius: 24, style: .continuous))
    }
}
#endif
