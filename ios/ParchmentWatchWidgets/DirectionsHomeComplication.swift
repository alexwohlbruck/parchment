import ParchmentKit
import SwiftUI
import WidgetKit

/// Home's glyph on a watch face (31g), with the travel time when the watch has one; opens the route to Home.
struct DirectionsHomeComplication: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "app.parchment.watch.directionsHome", provider: Provider()) { entry in
            FamilyReader { DirectionsHomeView(entry: entry, family: $0) }
                .containerBackground(.clear, for: .widget)
                .widgetURL(WatchDeepLink.home.url)
        }
        .configurationDisplayName(t("platform.shortcuts.directionsHome"))
        .supportedFamilies([.accessoryCircular, .accessoryCorner])
    }

    struct Provider: TimelineProvider {
        func placeholder(in context: Context) -> DirectionsHomeEntry { DirectionsHomeEntry(date: .now) }
        func getSnapshot(in context: Context, completion: @escaping (DirectionsHomeEntry) -> Void) { completion(DirectionsHomeEntry(date: .now, home: WatchGlancesFile.read().home)) }
        func getTimeline(in context: Context, completion: @escaping (Timeline<DirectionsHomeEntry>) -> Void) {
            completion(Timeline(entries: [DirectionsHomeEntry(date: .now, home: WatchGlancesFile.read().home)], policy: .never))
        }
    }
}
