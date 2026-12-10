import ParchmentKit
import SwiftUI
import WidgetKit

struct DirectionsHomeEntry: TimelineEntry {
    let date: Date
    /// Nil while signed out; an empty snapshot when there's no frequent yet.
    let snapshot: PlatformSnapshot?
}

/// Reloads only when the app changes the snapshot.
struct DirectionsHomeProvider: TimelineProvider {
    func placeholder(in context: Context) -> DirectionsHomeEntry { DirectionsHomeEntry(date: .now, snapshot: nil) }

    func getSnapshot(in context: Context, completion: @escaping (DirectionsHomeEntry) -> Void) {
        completion(DirectionsHomeEntry(date: .now, snapshot: PlatformSnapshotFile.read()))
    }

    func getTimeline(in context: Context, completion: @escaping (Timeline<DirectionsHomeEntry>) -> Void) {
        completion(Timeline(entries: [DirectionsHomeEntry(date: .now, snapshot: PlatformSnapshotFile.read())], policy: .never))
    }
}

struct DirectionsHomeWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "directions-home", provider: DirectionsHomeProvider()) { entry in
            DirectionsHomeView(entry: entry)
                .containerBackground(.fill.tertiary, for: .widget)
        }
        .configurationDisplayName("platform.widget.directionsHome.title")
        .description("platform.widget.directionsHome.description")
        .supportedFamilies([.systemSmall])
    }
}

private struct DirectionsHomeView: View {
    let entry: DirectionsHomeEntry

    var body: some View {
        if entry.snapshot == nil {
            WidgetMessage(text: "platform.widget.signIn")
        } else if let home = entry.snapshot?.home {
            VStack(alignment: .leading, spacing: 2) {
                Image(systemName: FrequentEntity.symbol(home.type))
                    .font(.title3.weight(.semibold))
                    .foregroundStyle(.white)
                    .frame(width: 44, height: 44)
                    .background(.tint, in: .circle)
                Spacer(minLength: 0)
                Text("platform.widget.directionsHome.title").font(.headline).lineLimit(2)
                Text(verbatim: home.name).font(.subheadline).foregroundStyle(.secondary).lineLimit(1)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .widgetURL(AppLinks.directions(to: .init(coordinates: home.coordinates, name: home.name, mode: entry.snapshot?.mode)))
        } else {
            WidgetMessage(text: "platform.widget.noPlaces", systemImage: "house.fill")
        }
    }
}
