import ActivityKit
import AppIntents
import SwiftUI
import ParchmentKit
import WidgetKit

/// Guidance on the lock screen and in the Dynamic Island: the next turn, its distance and road, the arrival time, and
/// End and Mute. A status replaces the turn with its headline; a stale card says to open the app.
struct GuidanceLiveActivityWidget: Widget {
    var body: some WidgetConfiguration {
        ActivityConfiguration(for: GuidanceActivityAttributes.self) { context in
            LockScreenCard(context: context)
                .activityBackgroundTint(Color(red: 0.07, green: 0.30, blue: 0.19))
                .activitySystemActionForegroundColor(.white)
                .widgetURL(URL(string: "parchment:///navigate"))
        } dynamicIsland: { context in
            DynamicIsland {
                DynamicIslandExpandedRegion(.leading) {
                    Maneuver(state: context.state, size: 40).padding(.leading, 4)
                }
                DynamicIslandExpandedRegion(.trailing) {
                    VStack(alignment: .trailing, spacing: 0) {
                        Text(context.state.arrival, style: .time).font(.headline).monospacedDigit()
                        Text(verbatim: context.state.remaining).font(.caption).foregroundStyle(.secondary)
                    }
                }
                DynamicIslandExpandedRegion(.center) {
                    VStack(spacing: 0) {
                        Text(verbatim: context.state.headline ?? context.state.distance).font(.title2.bold()).lineLimit(1)
                        if context.state.headline == nil, let road = context.state.road {
                            Text(verbatim: road).font(.subheadline).lineLimit(1).foregroundStyle(.secondary)
                        }
                    }
                }
                DynamicIslandExpandedRegion(.bottom) {
                    Actions(state: context.state).padding(.top, 4)
                }
            } compactLeading: {
                Maneuver(state: context.state, size: 20)
            } compactTrailing: {
                Text(verbatim: context.state.headline == nil ? context.state.distance : "").font(.caption.bold()).monospacedDigit()
            } minimal: {
                Maneuver(state: context.state, size: 18)
            }
            .widgetURL(URL(string: "parchment:///navigate"))
            .keylineTint(.green)
        }
    }
}

private struct LockScreenCard: View {
    let context: ActivityViewContext<GuidanceActivityAttributes>

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack(alignment: .center, spacing: 14) {
                Maneuver(state: context.state, size: 44)
                VStack(alignment: .leading, spacing: 2) {
                    if context.isStale {
                        Text("guidance.background.stale").font(.headline)
                    } else if let headline = context.state.headline {
                        Text(verbatim: headline).font(.title3.bold()).lineLimit(2)
                    } else {
                        Text(verbatim: context.state.distance).font(.title.bold()).monospacedDigit()
                        if let road = context.state.road { Text(verbatim: road).font(.headline).lineLimit(1).opacity(0.85) }
                    }
                }
                Spacer(minLength: 0)
                VStack(alignment: .trailing, spacing: 2) {
                    Text(context.state.arrival, style: .time).font(.headline).monospacedDigit()
                    Text(verbatim: context.state.remaining).font(.caption).opacity(0.8)
                }
            }
            Actions(state: context.state)
        }
        .foregroundStyle(.white)
        .padding(16)
    }
}

private struct Maneuver: View {
    let state: GuidanceActivityAttributes.ContentState
    let size: CGFloat

    var body: some View {
        if state.status == .arrived {
            Image(systemName: "flag.checkered").font(.system(size: size * 0.6, weight: .semibold)).frame(width: size, height: size)
        } else if state.headline != nil {
            Image(systemName: state.status == .locationOff ? "location.slash.fill" : "arrow.triangle.turn.up.right.diamond.fill")
                .font(.system(size: size * 0.6, weight: .semibold)).frame(width: size, height: size)
        } else {
            ManeuverIconView(kind: ManeuverKind(rawValue: state.maneuver) ?? .straight, exit: state.roundaboutExit, size: size)
        }
    }
}

private struct Actions: View {
    let state: GuidanceActivityAttributes.ContentState

    var body: some View {
        HStack(spacing: 10) {
            Button(intent: ToggleGuidanceMuteIntent()) {
                Label(state.muted ? "guidance.background.unmute" : "guidance.background.mute",
                      systemImage: state.muted ? "speaker.slash.fill" : "speaker.wave.2.fill")
                    .frame(maxWidth: .infinity)
            }
            .tint(.white.opacity(0.25))
            Button(intent: EndGuidanceIntent()) {
                Text("guidance.exitShort").frame(maxWidth: .infinity)
            }
            .tint(.red)
        }
        .buttonStyle(.borderedProminent)
        .buttonBorderShape(.capsule)
        .font(.subheadline.weight(.semibold))
    }
}
