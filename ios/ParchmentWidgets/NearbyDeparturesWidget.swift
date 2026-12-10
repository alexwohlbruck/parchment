import AppIntents
import ParchmentKit
import SwiftUI
import WidgetKit

struct NearbyEntry: TimelineEntry {
    enum Content {
        case stations([NearbyStation])
        case signedOut, noLocation, none
    }

    let date: Date
    let content: Content
}

/// The nearest stations to the last fix, or the saved stops when that fix is old or has none in reach. One entry a
/// minute while the runs last; a new board after the second run leaves, never within 10 minutes.
struct NearbyProvider: TimelineProvider {
    static let kind = "nearby-departures"
    static let minimumReload: TimeInterval = 600

    func placeholder(in context: Context) -> NearbyEntry { NearbyEntry(date: .now, content: .none) }

    func getSnapshot(in context: Context, completion: @escaping @Sendable (NearbyEntry) -> Void) {
        Task { @MainActor in completion(await timeline().entries.first ?? placeholder(in: context)) }
    }

    func getTimeline(in context: Context, completion: @escaping @Sendable (Timeline<NearbyEntry>) -> Void) {
        Task { @MainActor in completion(await timeline()) }
    }

    @MainActor
    private func timeline(now: Date = .now) async -> Timeline<NearbyEntry> {
        let once = { (content: NearbyEntry.Content) in
            Timeline(entries: [NearbyEntry(date: now, content: content)], policy: .after(now.addingTimeInterval(Self.minimumReload)))
        }
        guard let snapshot = PlatformSnapshotFile.read(), let api = SharedApi.client(snapshot) else { return once(.signedOut) }
        var stations: [NearbyStation] = []
        if let fix = WidgetLocation.fix, now.timeIntervalSince(fix.at) < NearbyDepartures.staleFix {
            stations = await WidgetSources.stations(near: fix.coordinates, api: api, now: now)
        }
        if stations.isEmpty {
            for stop in snapshot.stops.prefix(2) {
                stations += await WidgetSources.stations(near: stop.coordinates, api: api, now: now, maxStations: 1)
            }
        }
        if stations.isEmpty { return once(WidgetLocation.fix == nil && snapshot.stops.isEmpty ? .noLocation : .none) }
        let runs = Set(stations.flatMap { $0.lines.flatMap(\.departures) }).sorted()
        let reload = max(now.addingTimeInterval(Self.minimumReload), runs.dropFirst().first ?? .distantPast)
        let entries = (0..<30).map { NearbyEntry(date: now.addingTimeInterval(Double($0) * 60), content: .stations(stations)) }
        return Timeline(entries: entries, policy: .after(reload))
    }
}

struct NearbyDeparturesWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: NearbyProvider.kind, provider: NearbyProvider()) { entry in
            NearbyView(entry: entry)
                .containerBackground(.fill.tertiary, for: .widget)
        }
        .configurationDisplayName("platform.widget.nearby.title")
        .description("platform.widget.nearby.description")
        .supportedFamilies([.systemSmall, .systemMedium, .systemLarge])
    }
}

private struct NearbyView: View {
    let entry: NearbyEntry

    @Environment(\.widgetFamily) private var family

    var body: some View {
        switch entry.content {
        case .signedOut: WidgetMessage(text: "platform.widget.signIn")
        case .noLocation: WidgetMessage(text: "platform.widget.noLocation", systemImage: "location.fill")
        case .none: WidgetMessage(text: "platform.widget.nearby.none", systemImage: "tram.fill")
        case .stations(let all):
            let stations = NearbyDepartures.at(entry.date, all).filter { !$0.lines.isEmpty }
            if let first = stations.first {
                switch family {
                case .systemSmall: SmallNearby(station: first, now: entry.date)
                case .systemLarge: board(Array(stations.prefix(2)), rows: stations.count > 1 ? 4 : 8)
                default: board([first], rows: 4)
                }
            } else {
                WidgetMessage(text: "platform.widget.noDepartures", systemImage: "tram.fill")
            }
        }
    }

    private func board(_ stations: [NearbyStation], rows: Int) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            ForEach(stations) { station in
                VStack(alignment: .leading, spacing: 6) {
                    StationHeader(station: station)
                    ForEach(station.lines.prefix(rows)) { line in
                        Link(destination: AppLinks.path(station.path)) { NearbyRow(line: line, now: entry.date) }
                    }
                }
            }
            Spacer(minLength: 0)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
    }
}

/// The station's name, which refreshes the board when tapped.
private struct StationHeader: View {
    let station: NearbyStation

    var body: some View {
        Button(intent: RefreshWidgetIntent()) {
            HStack(spacing: 5) {
                Image(systemName: "tram.fill").font(.caption2.weight(.semibold)).foregroundStyle(.tint).widgetAccentable()
                Text(verbatim: station.name).font(.footnote.weight(.semibold)).foregroundStyle(.secondary).lineLimit(1)
                Spacer(minLength: 0)
            }
        }
        .buttonStyle(.plain)
        .accessibilityHint(Text("platform.widget.refresh"))
    }
}

/// A line's bullet, with the alert glyph on it while an alert is in effect.
private struct AlertBullet: View {
    let line: NearbyStation.Line
    var size: RouteBullet.Size = .sm

    var body: some View {
        WidgetBullet(bullet: line.bullet, size: size)
            .overlay(alignment: .topTrailing) {
                if line.alert {
                    Image(systemName: "exclamationmark.triangle.fill")
                        .font(.system(size: 9, weight: .bold))
                        .symbolRenderingMode(.palette)
                        .foregroundStyle(.black, .yellow)
                        .offset(x: 5, y: -5)
                }
            }
    }
}

private struct NearbyRow: View {
    let line: NearbyStation.Line
    let now: Date

    var body: some View {
        let times = NearbyDepartures.times(line.departures, now: now)
        HStack(spacing: 8) {
            AlertBullet(line: line).frame(minWidth: 30, alignment: .leading)
            Text(verbatim: line.headsign).font(.subheadline).lineLimit(1)
            Spacer(minLength: 6)
            HStack(alignment: .firstTextBaseline, spacing: 5) {
                Text(verbatim: times.next)
                    .font(.subheadline.weight(.semibold)).monospacedDigit()
                    .foregroundStyle(line.realtime ? Color.green : Color.primary)
                if let later = times.later {
                    Text(verbatim: later).font(.caption).monospacedDigit().foregroundStyle(.secondary).lineLimit(1)
                }
            }
            .layoutPriority(1)
        }
        .frame(height: 24)
    }
}

private struct SmallNearby: View {
    let station: NearbyStation
    let now: Date

    var body: some View {
        let line = station.lines[0]
        let times = NearbyDepartures.times(line.departures, now: now)
        VStack(alignment: .leading, spacing: 0) {
            StationHeader(station: station)
            Spacer(minLength: 6)
            HStack(spacing: 6) {
                AlertBullet(line: line, size: .md)
                Text(verbatim: line.headsign).font(.subheadline.weight(.semibold)).lineLimit(2).minimumScaleFactor(0.85)
            }
            Spacer(minLength: 4)
            Text(verbatim: times.next)
                .font(.system(size: 30, weight: .bold, design: .rounded)).monospacedDigit()
                .foregroundStyle(line.realtime ? Color.green : Color.primary)
                .lineLimit(1).minimumScaleFactor(0.6)
            Text(verbatim: times.later ?? " ").font(.caption).foregroundStyle(.secondary).lineLimit(1)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        .widgetURL(AppLinks.path(station.path))
    }
}
