import ParchmentKit
import SwiftUI
import WidgetKit

/// Home's glyph on a watch face (31g), with the travel time when the watch has one; opens the route to Home.
struct DirectionsHomeComplication: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "app.parchment.watch.directionsHome", provider: Provider()) { entry in
            DirectionsHomeView(entry: entry)
                .containerBackground(.clear, for: .widget)
                .widgetURL(WatchDeepLink.home.url)
        }
        .configurationDisplayName(t("platform.shortcuts.directionsHome"))
        .supportedFamilies([.accessoryCircular, .accessoryCorner])
    }

    struct Entry: TimelineEntry {
        var date: Date
        var home: WatchGlances.Home?
    }

    struct Provider: TimelineProvider {
        func placeholder(in context: Context) -> Entry { Entry(date: .now) }
        func getSnapshot(in context: Context, completion: @escaping (Entry) -> Void) { completion(Entry(date: .now, home: WatchGlancesFile.read().home)) }
        func getTimeline(in context: Context, completion: @escaping (Timeline<Entry>) -> Void) {
            completion(Timeline(entries: [Entry(date: .now, home: WatchGlancesFile.read().home)], policy: .never))
        }
    }
}

private struct DirectionsHomeView: View {
    let entry: DirectionsHomeComplication.Entry
    @Environment(\.widgetFamily) private var family

    var body: some View {
        let time = entry.home?.seconds.map { DurationFormat.short($0) }
        Group {
            if family == .accessoryCorner {
                Image(systemName: "house.fill")
                    .font(.title3)
                    .widgetAccentable()
                    .widgetLabel { if let time { Text(verbatim: time) } }
            } else {
                ZStack {
                    AccessoryWidgetBackground()
                    VStack(spacing: 0) {
                        Image(systemName: "house.fill")
                            .font(time == nil ? .title3 : .body)
                            .widgetAccentable()
                        if let time {
                            Text(verbatim: time)
                                .font(.caption2)
                                .minimumScaleFactor(0.7)
                        }
                    }
                }
            }
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel([t("platform.shortcuts.directionsHome"), time].compactMap { $0 }.joined(separator: ", "))
    }
}
