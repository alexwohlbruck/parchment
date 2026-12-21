import ParchmentKit
import SwiftUI
import WidgetKit

/// The next turn in the Smart Stack while the watch guides on its own (31h). The phone's trips reach the Smart Stack
/// as its Live Activity instead.
struct GuidanceComplication: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "app.parchment.watch.guidance", provider: Provider()) { entry in
            FamilyReader { GuidanceComplicationView(state: entry.state, family: $0) }
                .containerBackground(.clear, for: .widget)
                .widgetURL(WatchDeepLink.guidance.url)
        }
        .configurationDisplayName(t("watch.widget.guidance.title"))
        .description(t("watch.widget.guidance.description"))
        .supportedFamilies([.accessoryRectangular, .accessoryCircular])
    }

    struct Entry: TimelineEntry {
        var date: Date
        var state: WatchGuidanceState?
    }

    struct Provider: TimelineProvider {
        func placeholder(in context: Context) -> Entry { Entry(date: .now) }

        func getSnapshot(in context: Context, completion: @escaping (Entry) -> Void) {
            completion(Entry(date: .now, state: WatchGlancesFile.read().guidance))
        }

        func getTimeline(in context: Context, completion: @escaping (Timeline<Entry>) -> Void) {
            completion(Timeline(entries: [Entry(date: .now, state: WatchGlancesFile.read().guidance)], policy: .never))
        }

        /// Raised for the length of the trip.
        func relevance() async -> WidgetRelevance<Void> {
            guard let window = WatchGuidanceGlance.relevantWindow(WatchGlancesFile.read().guidance, now: .now) else { return WidgetRelevance([]) }
            return WidgetRelevance([WidgetRelevanceAttribute(context: .date(interval: window, kind: .default))])
        }
    }
}

private struct GuidanceComplicationView: View {
    let state: WatchGuidanceState?
    let family: WidgetFamily

    var body: some View {
        if let state {
            switch family {
            case .accessoryCircular: circular(state)
            default: rectangular(state)
            }
        } else {
            Label(t("watch.widget.guidance.idle"), systemImage: "arrow.triangle.turn.up.right.diamond")
                .font(.headline)
        }
    }

    private func circular(_ state: WatchGuidanceState) -> some View {
        VStack(spacing: 0) {
            glyph(state, size: 22)
            Text(verbatim: WatchGuidanceDisplay.title(state))
                .font(.caption2.bold())
                .monospacedDigit()
                .minimumScaleFactor(0.6)
                .lineLimit(1)
        }
        .widgetAccentable()
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(WatchGuidanceDisplay.spoken(state))
    }

    private func rectangular(_ state: WatchGuidanceState) -> some View {
        HStack(spacing: 8) {
            glyph(state, size: 30)
                .widgetAccentable()
            VStack(alignment: .leading, spacing: 0) {
                Text(verbatim: WatchGuidanceDisplay.title(state))
                    .font(.headline)
                    .monospacedDigit()
                    .lineLimit(1)
                if let road = WatchGuidanceDisplay.road(state), road != WatchGuidanceDisplay.title(state) {
                    Text(verbatim: road)
                        .lineLimit(1)
                }
                Text(t("guidance.background.eta", ["time": state.arrival.formatted(date: .omitted, time: .shortened)]))
                    .foregroundStyle(.secondary)
                    .lineLimit(1)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .accessibilityElement(children: .combine)
    }

    @ViewBuilder
    private func glyph(_ state: WatchGuidanceState, size: CGFloat) -> some View {
        switch WatchGuidanceDisplay.card(state) {
        case .transit(let transit):
            RouteBullet(label: transit.line.name, color: transit.line.color, textColor: transit.line.textColor, size: .sm)
        case .handoff(let kind):
            Image(systemName: kind.symbol)
                .font(.system(size: size * 0.6, weight: .semibold))
                .frame(width: size, height: size)
        default:
            ManeuverIconView(kind: ManeuverKind(rawValue: state.maneuver) ?? .straight, exit: state.roundaboutExit, size: size)
        }
    }
}
