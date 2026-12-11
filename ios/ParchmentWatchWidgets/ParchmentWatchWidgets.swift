import ParchmentKit
import SwiftUI
import WidgetKit

@main
struct ParchmentWatchWidgets: WidgetBundle {
    var body: some Widget {
        DirectionsHomeComplication()
    }
}

/// Home's glyph on a watch face, opening the app (31g adds the travel time and the route).
struct DirectionsHomeComplication: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "app.parchment.watch.directionsHome", provider: Provider()) { _ in
            ZStack {
                AccessoryWidgetBackground()
                Image(systemName: "house.fill")
                    .widgetAccentable()
            }
            .accessibilityLabel(t("platform.shortcuts.directionsHome"))
            .containerBackground(.clear, for: .widget)
        }
        .configurationDisplayName(t("platform.shortcuts.directionsHome"))
        .supportedFamilies([.accessoryCircular, .accessoryCorner])
    }

    struct Provider: TimelineProvider {
        func placeholder(in context: Context) -> SimpleEntry { SimpleEntry(date: .now) }
        func getSnapshot(in context: Context, completion: @escaping (SimpleEntry) -> Void) { completion(SimpleEntry(date: .now)) }
        func getTimeline(in context: Context, completion: @escaping (Timeline<SimpleEntry>) -> Void) {
            completion(Timeline(entries: [SimpleEntry(date: .now)], policy: .never))
        }
    }

    struct SimpleEntry: TimelineEntry {
        var date: Date
    }
}
