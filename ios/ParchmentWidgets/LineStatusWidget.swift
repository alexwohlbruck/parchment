import ParchmentKit
import SwiftUI
import WidgetKit

struct LineStatusEntry: TimelineEntry {
    enum Content {
        case status([WatchedLine], [LineProblem])
        case signedOut, noLines
    }

    let date: Date
    let content: Content
}

/// Asks the alert feed about the lines the user rides every 30 minutes.
struct LineStatusProvider: TimelineProvider {
    static let kind = "line-status"
    static let reload: TimeInterval = 30 * 60

    func placeholder(in context: Context) -> LineStatusEntry { LineStatusEntry(date: .now, content: .status([], [])) }

    func getSnapshot(in context: Context, completion: @escaping @Sendable (LineStatusEntry) -> Void) {
        Task { @MainActor in completion(await entry()) }
    }

    func getTimeline(in context: Context, completion: @escaping @Sendable (Timeline<LineStatusEntry>) -> Void) {
        Task { @MainActor in
            let now = Date.now
            completion(Timeline(entries: [await entry(now: now)], policy: .after(now.addingTimeInterval(Self.reload))))
        }
    }

    @MainActor
    private func entry(now: Date = .now) async -> LineStatusEntry {
        guard let snapshot = PlatformSnapshotFile.read(), let api = SharedApi.client(snapshot) else {
            return LineStatusEntry(date: now, content: .signedOut)
        }
        let lines = LineStatus.watched(WidgetFeedFile.read().lines, ridden: TripMemoryFile.read().recentLines(now: now))
        guard !lines.isEmpty else { return LineStatusEntry(date: now, content: .noLines) }
        return LineStatusEntry(date: now, content: .status(lines, await WidgetSources.problems(lines, api: api, now: now)))
    }
}

struct LineStatusWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: LineStatusProvider.kind, provider: LineStatusProvider()) { entry in
            LineStatusView(entry: entry)
                .containerBackground(.fill.tertiary, for: .widget)
        }
        .configurationDisplayName("platform.widget.lines.title")
        .description("platform.widget.lines.description")
        .supportedFamilies([.systemSmall, .accessoryRectangular, .accessoryInline])
    }
}

private struct LineStatusView: View {
    let entry: LineStatusEntry

    @Environment(\.widgetFamily) private var family

    var body: some View {
        switch entry.content {
        case .signedOut: WidgetMessage(text: "platform.widget.signIn")
        case .noLines: WidgetMessage(text: "platform.widget.lines.none", systemImage: "tram.fill")
        case .status(let lines, let problems):
            switch family {
            case .accessoryInline: inline(problems)
            case .accessoryRectangular: rectangular(lines, problems)
            default: small(lines, problems)
            }
        }
    }

    @ViewBuilder
    private func inline(_ problems: [LineProblem]) -> some View {
        if let first = problems.first {
            Label { Text(verbatim: "\(first.line.name) · \(first.label)") } icon: { Image(systemName: "exclamationmark.triangle.fill") }
        } else {
            Label { Text("platform.widget.lines.normal") } icon: { Image(systemName: "checkmark.circle.fill") }
        }
    }

    @ViewBuilder
    private func rectangular(_ lines: [WatchedLine], _ problems: [LineProblem]) -> some View {
        VStack(alignment: .leading, spacing: 1) {
            if let first = problems.first {
                Label { Text(verbatim: first.line.name) } icon: { Image(systemName: "exclamationmark.triangle.fill") }
                    .font(.headline).widgetAccentable().lineLimit(1)
                Text(verbatim: first.label).font(.body.weight(.semibold)).lineLimit(1)
                Text(verbatim: first.header).font(.caption).foregroundStyle(.secondary).lineLimit(1)
            } else {
                Label { Text("platform.widget.lines.title") } icon: { Image(systemName: "checkmark.circle.fill") }
                    .font(.headline).widgetAccentable()
                Text("platform.widget.lines.normal").font(.caption).lineLimit(2)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private func small(_ lines: [WatchedLine], _ problems: [LineProblem]) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            if let first = problems.first {
                HStack(spacing: 6) {
                    WidgetBullet(bullet: first.line.bullet, size: .md)
                    Spacer(minLength: 0)
                    Image(systemName: "exclamationmark.triangle.fill")
                        .font(.title3).symbolRenderingMode(.multicolor).widgetAccentable()
                }
                Spacer(minLength: 2)
                let named = first.line.name != first.line.bullet.label
                if named { Text(verbatim: first.line.name).font(.subheadline.weight(.semibold)).lineLimit(1) }
                Text(verbatim: first.label)
                    .font(.title3.weight(.bold)).foregroundStyle(first.severe ? Color.red : Color.orange)
                    .lineLimit(2).minimumScaleFactor(0.8).widgetAccentable()
                Text(verbatim: first.header).font(.caption).foregroundStyle(.secondary).lineLimit(problems.count > 1 && named ? 1 : 2)
                if problems.count > 1 {
                    HStack(spacing: 3) {
                        ForEach(problems.dropFirst().prefix(3)) { WidgetBullet(bullet: $0.line.bullet) }
                        Text(verbatim: t("directions.moreArrivalPoints", ["count": problems.count - 1]))
                            .font(.caption2).foregroundStyle(.secondary).lineLimit(1)
                    }
                }
            } else {
                Image(systemName: "checkmark.circle.fill").font(.title2).foregroundStyle(.green).widgetAccentable()
                Spacer(minLength: 2)
                Text("platform.widget.lines.normal").font(.headline).lineLimit(3).minimumScaleFactor(0.85)
                Spacer(minLength: 2)
                HStack(spacing: 3) {
                    ForEach(lines.prefix(5)) { WidgetBullet(bullet: $0.bullet) }
                }
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        .widgetURL(problems.first?.line.path.map(AppLinks.path))
    }
}
