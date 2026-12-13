import ActivityKit
import SwiftUI
import WidgetKit

private typealias Metrics = Tokens.Layout.LiveActivity

/// The chant on the lock screen and in the Dynamic Island, as the Clock's timer is: the session's own artwork and name,
/// the time left counting down (or the time chanted, when it plays until stopped; or the time in meditation after it),
/// the rounds, a fine line of progress, and pause / resume. The time and progress tick by themselves; the app updates
/// the rounds and the phase (ChantLiveActivity.swift in the app). The views are in Shared/ChantActivityViews.swift.
@main
struct ChantActivityBundle: WidgetBundle {
    var body: some Widget { ChantLiveActivityWidget() }
}

struct ChantLiveActivityWidget: Widget {
    var body: some WidgetConfiguration {
        ActivityConfiguration(for: ChantActivityAttributes.self) { context in
            ChantActivityCard(attributes: context.attributes, state: context.state)
                .activityBackgroundTint(Color.black.opacity(Tokens.Color.Veil.liveActivity))
                .activitySystemActionForegroundColor(ChantActivityLook(context.attributes).accent)
        } dynamicIsland: { context in
            let look = ChantActivityLook(context.attributes)
            let attributes = context.attributes, state = context.state
            return DynamicIsland {
                DynamicIslandExpandedRegion(.leading) {
                    ChantActivityArtwork(look: look, size: Metrics.islandArtwork).padding(.leading, Metrics.islandInset)
                }
                DynamicIslandExpandedRegion(.trailing) {
                    if let action = state.phase.action {
                        ChantActivityToggle(look: look, action: action, run: attributes.run, size: Metrics.islandToggle)
                            .padding(.trailing, Metrics.islandInset)
                    }
                }
                DynamicIslandExpandedRegion(.center) {
                    ChantActivityIslandCenter(attributes: attributes)
                }
                DynamicIslandExpandedRegion(.bottom) {
                    ChantActivityIslandBottom(attributes: attributes, state: state)
                }
            } compactLeading: {
                ChantActivityCompactLeading(attributes: attributes)
            } compactTrailing: {
                ChantActivityCompactTrailing(attributes: attributes, state: state)
            } minimal: {
                ChantActivityMinimal(attributes: attributes, state: state)
            }
            .keylineTint(look.accent)
        }
    }
}
