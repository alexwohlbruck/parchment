import AppIntents
import ParchmentKit
import SwiftUI
import WidgetKit

struct DeparturesEntry: TimelineEntry {
    enum Content {
        case board(PlatformSnapshot.Stop, [BoardRows.Row])
        case signedOut, noStops, unavailable(PlatformSnapshot.Stop)
    }

    let date: Date
    let content: Content
}

/// One entry per run leaving, so a gone run drops off without a request; a new board after the second run leaves, and
/// no more often than every 10 minutes.
struct DeparturesProvider: AppIntentTimelineProvider {
    static let minimumReload: TimeInterval = 600
    static let minuteEntries = 30

    func placeholder(in context: Context) -> DeparturesEntry {
        DeparturesEntry(date: .now, content: .noStops)
    }

    func snapshot(for configuration: DeparturesWidgetConfiguration, in context: Context) async -> DeparturesEntry {
        await entries(configuration, family: context.family).first ?? placeholder(in: context)
    }

    func timeline(for configuration: DeparturesWidgetConfiguration, in context: Context) async -> Timeline<DeparturesEntry> {
        let entries = await entries(configuration, family: context.family)
        let rows: [BoardRows.Row] = if case .board(_, let rows) = entries.first?.content { rows } else { [] }
        let changes = BoardRows.changes(rows)
        let reload = max(Date.now.addingTimeInterval(Self.minimumReload), changes.dropFirst().first ?? .distantPast)
        return Timeline(entries: entries, policy: .after(reload))
    }

    @MainActor
    private func entries(_ configuration: DeparturesWidgetConfiguration, family: WidgetFamily) async -> [DeparturesEntry] {
        let now = Date.now
        guard let snapshot = PlatformSnapshotFile.read(), let api = SharedApi.client(snapshot) else {
            return [DeparturesEntry(date: now, content: .signedOut)]
        }
        guard let stop = configuration.stop?.stop ?? snapshot.stops.first else { return [DeparturesEntry(date: now, content: .noStops)] }
        guard let board = try? await StopBoardService.board(stop, api: api) else {
            return [DeparturesEntry(date: now, content: .unavailable(stop))]
        }
        let limit = family == .systemMedium ? 4 : 2
        let unknown = t("place.transit.unknownDirection")
        let index = await BulletIndexService.load(at: [stop.coordinates], api: api, now: now)
        let point = board.point ?? stop.coordinates
        let all = BoardRows.make(board.departures, now: now, unknownDirection: unknown, limit: 12, runs: 4) { index.bullet($0, at: point) }
        let moments = (0..<Self.minuteEntries).map { now.addingTimeInterval(Double($0) * 60) }
        return moments.map { moment in
            DeparturesEntry(date: moment, content: .board(stop, BoardRows.at(moment, all, limit: limit)))
        }
    }
}

struct DeparturesWidget: Widget {
    var body: some WidgetConfiguration {
        AppIntentConfiguration(kind: "departures", intent: DeparturesWidgetConfiguration.self, provider: DeparturesProvider()) { entry in
            DeparturesWidgetView(entry: entry)
                .containerBackground(.fill.tertiary, for: .widget)
        }
        .configurationDisplayName("platform.widget.departures.title")
        .description("platform.widget.departures.description")
        .supportedFamilies([.systemSmall, .systemMedium, .accessoryRectangular])
    }
}

struct DeparturesWidgetView: View {
    let entry: DeparturesEntry

    @Environment(\.widgetFamily) private var family

    var body: some View {
        switch entry.content {
        case .signedOut:
            WidgetMessage(text: "platform.widget.signIn")
        case .noStops:
            WidgetMessage(text: "platform.widget.noPlaces", systemImage: "tram.fill")
        case .unavailable(let stop):
            board(stop, rows: []).widgetURL(AppLinks.path(stop.path))
        case .board(let stop, let rows):
            board(stop, rows: rows).widgetURL(AppLinks.path(stop.path))
        }
    }

    @ViewBuilder
    private func board(_ stop: PlatformSnapshot.Stop, rows: [BoardRows.Row]) -> some View {
        if family == .accessoryRectangular {
            VStack(alignment: .leading, spacing: 1) {
                Text(verbatim: stop.name).font(.headline).widgetAccentable().lineLimit(1)
                ForEach(rows) { row in
                    HStack(spacing: 4) {
                        Text(verbatim: row.bullet.label).fontWeight(.semibold)
                        Text(verbatim: row.headsign).foregroundStyle(.secondary).lineLimit(1)
                        Spacer(minLength: 2)
                        BoardCountdown(date: row.departures[0], now: entry.date)
                    }
                    .font(.caption)
                }
                if rows.isEmpty { Text("platform.widget.noDepartures").font(.caption).foregroundStyle(.secondary) }
            }
        } else {
            VStack(alignment: .leading, spacing: family == .systemSmall ? 6 : 4) {
                HStack(alignment: .firstTextBaseline) {
                    Text(verbatim: stop.name).font(.subheadline.weight(.semibold)).lineLimit(1)
                    Spacer(minLength: 4)
                    Button(intent: RefreshWidgetIntent()) {
                        Image(systemName: "arrow.clockwise").font(.caption.weight(.semibold))
                    }
                    .buttonStyle(.plain)
                    .foregroundStyle(.secondary)
                    .accessibilityLabel(Text("platform.widget.refresh"))
                }
                if rows.isEmpty {
                    Spacer(minLength: 0)
                    Text("platform.widget.noDepartures").font(.subheadline).foregroundStyle(.secondary)
                    Spacer(minLength: 0)
                } else {
                    ForEach(rows) { row in
                        if family == .systemSmall { SmallRow(row: row, now: entry.date) } else { BoardRowView(row: row, now: entry.date) }
                    }
                    Spacer(minLength: 0)
                }
            }
        }
    }
}

private struct SmallRow: View {
    let row: BoardRows.Row
    let now: Date

    var body: some View {
        VStack(alignment: .leading, spacing: 1) {
            HStack(spacing: 6) {
                RouteBullet(row.bullet)
                BoardCountdown(date: row.departures[0], now: now)
                    .font(.headline)
                    .foregroundStyle(row.realtime ? Color.green : Color.primary)
            }
            Text(verbatim: row.headsign).font(.caption).foregroundStyle(.secondary).lineLimit(1)
        }
    }
}
