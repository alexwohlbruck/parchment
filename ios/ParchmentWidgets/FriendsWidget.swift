import ParchmentKit
import SwiftUI
import UIKit
import WidgetKit

struct FriendsEntry: TimelineEntry {
    enum Content {
        case friends([FriendRow], units: UnitSystem)
        case signedOut, none
    }

    let date: Date
    let content: Content
}

/// Friends from the app's feed, by distance from the last fix; every 15 minutes, as positions age.
struct FriendsProvider: TimelineProvider {
    static let kind = "friends"

    func placeholder(in context: Context) -> FriendsEntry { FriendsEntry(date: .now, content: .none) }

    func getSnapshot(in context: Context, completion: @escaping @Sendable (FriendsEntry) -> Void) { completion(entry(now: .now)) }

    func getTimeline(in context: Context, completion: @escaping @Sendable (Timeline<FriendsEntry>) -> Void) {
        let now = Date.now
        completion(Timeline(entries: [entry(now: now)], policy: .after(now.addingTimeInterval(15 * 60))))
    }

    private func entry(now: Date) -> FriendsEntry {
        guard let snapshot = PlatformSnapshotFile.read() else { return FriendsEntry(date: now, content: .signedOut) }
        let rows = FriendsNearby.rows(WidgetFeedFile.read().friends, here: WidgetLocation.last, now: now)
        return FriendsEntry(date: now, content: rows.isEmpty ? .none : .friends(rows, units: snapshot.units))
    }
}

struct FriendsWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: FriendsProvider.kind, provider: FriendsProvider()) { entry in
            FriendsView(entry: entry).containerBackground(.fill.tertiary, for: .widget)
        }
        .configurationDisplayName("platform.widget.friends.title")
        .description("platform.widget.friends.description")
        .supportedFamilies([.systemSmall, .systemMedium, .accessoryRectangular])
    }
}

/// A friend's picture, else their initials on their colour.
struct FriendAvatar: View {
    let friend: WidgetFriend
    var size: CGFloat = 32

    @Environment(\.widgetRenderingMode) private var renderingMode

    var body: some View {
        Group {
            if let image = friend.avatar.flatMap(AppGroup.read).flatMap({ UIImage(data: $0, scale: 3) }) {
                Image(uiImage: image).resizable().widgetAccentedRenderingMode(.desaturated).scaledToFill()
            } else {
                Text(verbatim: friend.initials)
                    .font(.system(size: size * 0.4, weight: .semibold))
                    .foregroundStyle(renderingMode == .fullColor ? AnyShapeStyle(.white) : AnyShapeStyle(.primary))
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                    .background(renderingMode == .fullColor ? AnyShapeStyle(Color(css: friend.color)) : AnyShapeStyle(.fill.secondary))
            }
        }
        .frame(width: size, height: size)
        .clipShape(.circle)
    }
}

/// "Downtown · 2 mi · 5m ago", leaving out what isn't known.
func friendLine(_ row: FriendRow, units: UnitSystem, now: Date) -> String {
    let distance = row.meters.map { DistanceFormat.format(meters: $0, units: units) }
    let ago = FriendsNearby.ago(row.friend.updatedAt, now: now)
    if let place = row.friend.place, let distance {
        return t("platform.widget.friends.fresh", ["place": place, "distance": distance, "ago": ago])
    }
    return [row.friend.place, distance, ago].compactMap { $0 }.joined(separator: " · ")
}

private struct FriendsView: View {
    let entry: FriendsEntry

    @Environment(\.widgetFamily) private var family

    var body: some View {
        switch entry.content {
        case .signedOut: WidgetMessage(text: "platform.widget.signIn")
        case .none: WidgetMessage(text: "platform.widget.friends.none", systemImage: "person.2.fill")
        case .friends(let rows, let units):
            switch family {
            case .accessoryRectangular: rectangular(rows[0], units: units)
            case .systemMedium: list(Array(rows.prefix(4)), units: units)
            default: small(rows[0], units: units)
            }
        }
    }

    private func small(_ row: FriendRow, units: UnitSystem) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            FriendAvatar(friend: row.friend, size: 48)
            Spacer(minLength: 4)
            Text(verbatim: row.friend.name).font(.headline).lineLimit(1)
            if let place = row.friend.place { Text(verbatim: place).font(.subheadline).lineLimit(1) }
            Text(verbatim: [row.meters.map { DistanceFormat.format(meters: $0, units: units) }, FriendsNearby.ago(row.friend.updatedAt, now: entry.date)]
                .compactMap { $0 }.joined(separator: " · "))
                .font(.caption).foregroundStyle(.secondary).lineLimit(1)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        .widgetURL(AppLinks.path(row.friend.path))
    }

    private func list(_ rows: [FriendRow], units: UnitSystem) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            ForEach(rows) { row in
                Link(destination: AppLinks.path(row.friend.path)) {
                    HStack(spacing: 10) {
                        FriendAvatar(friend: row.friend, size: 30)
                        VStack(alignment: .leading, spacing: 0) {
                            Text(verbatim: row.friend.name).font(.subheadline.weight(.semibold)).lineLimit(1)
                            Text(verbatim: friendLine(row, units: units, now: entry.date)).font(.caption).foregroundStyle(.secondary).lineLimit(1)
                        }
                        Spacer(minLength: 0)
                    }
                }
            }
            Spacer(minLength: 0)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
    }

    private func rectangular(_ row: FriendRow, units: UnitSystem) -> some View {
        VStack(alignment: .leading, spacing: 1) {
            Label { Text(verbatim: row.friend.name) } icon: { Image(systemName: "person.fill") }.font(.headline).widgetAccentable().lineLimit(1)
            if let place = row.friend.place { Text(verbatim: place).font(.body).lineLimit(1) }
            Text(verbatim: [row.meters.map { DistanceFormat.format(meters: $0, units: units) }, FriendsNearby.ago(row.friend.updatedAt, now: entry.date)]
                .compactMap { $0 }.joined(separator: " · ")).font(.caption).foregroundStyle(.secondary).lineLimit(1)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .widgetURL(AppLinks.path(row.friend.path))
    }
}
