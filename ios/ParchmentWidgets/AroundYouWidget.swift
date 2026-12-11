import ParchmentKit
import SwiftUI
import WidgetKit

struct AroundYouEntry: TimelineEntry {
    enum Content {
        case map(WidgetFeed, places: [Coordinates], here: Coordinates?)
        case signedOut
    }

    let date: Date
    let content: Content
}

/// The app's map snapshot around the user with friends, saved places and the position dot laid on by the widget; every
/// 15 minutes, as friends move.
struct AroundYouProvider: TimelineProvider {
    static let kind = "around-you"

    func placeholder(in context: Context) -> AroundYouEntry { AroundYouEntry(date: .now, content: .signedOut) }

    func getSnapshot(in context: Context, completion: @escaping @Sendable (AroundYouEntry) -> Void) { completion(entry(now: .now)) }

    func getTimeline(in context: Context, completion: @escaping @Sendable (Timeline<AroundYouEntry>) -> Void) {
        let now = Date.now
        completion(Timeline(entries: [entry(now: now)], policy: .after(now.addingTimeInterval(15 * 60))))
    }

    private func entry(now: Date) -> AroundYouEntry {
        guard let snapshot = PlatformSnapshotFile.read() else { return AroundYouEntry(date: now, content: .signedOut) }
        let places = snapshot.frequents.map(\.coordinates) + snapshot.places.map(\.coordinates)
        return AroundYouEntry(date: now, content: .map(WidgetFeedFile.read(), places: places, here: WidgetLocation.last))
    }
}

struct AroundYouWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: AroundYouProvider.kind, provider: AroundYouProvider()) { entry in
            AroundYouView(entry: entry)
        }
        .configurationDisplayName("platform.widget.around.title")
        .description("platform.widget.around.description")
        .supportedFamilies([.systemSmall, .systemMedium, .systemLarge])
        .contentMarginsDisabled()
    }
}

/// A point moved in from the edges and above the credit line, so a marker drawn there stays whole.
private func inside(_ point: CGPoint, _ size: CGSize, inset: CGFloat) -> CGPoint {
    CGPoint(x: min(max(point.x, inset), size.width - inset), y: min(max(point.y, inset), size.height - MapCredit.height - inset))
}

private struct AroundYouView: View {
    let entry: AroundYouEntry

    @Environment(\.widgetFamily) private var family
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.widgetRenderingMode) private var renderingMode

    private var familyKey: String {
        switch family {
        case .systemSmall: "small"
        case .systemLarge: "large"
        default: "medium"
        }
    }

    var body: some View {
        switch entry.content {
        case .signedOut:
            WidgetMessage(text: "platform.widget.signIn").padding().containerBackground(.fill.tertiary, for: .widget)
        case .map(let feed, let places, let here):
            if let map = WidgetMapImage(feed.maps, family: familyKey, dark: colorScheme == .dark) {
                content(map: map, feed: feed, places: places, here: here)
            } else {
                WidgetMessage(text: "platform.widget.around.noMap", systemImage: "map.fill").padding().containerBackground(.fill.tertiary, for: .widget)
            }
        }
    }

    private func content(map: WidgetMapImage, feed: WidgetFeed, places: [Coordinates], here: Coordinates?) -> some View {
        let frame = map.snapshot.frame
        let friends = FriendsNearby.rows(feed.friends, here: here ?? frame.center, now: entry.date).map(\.friend).filter { frame.contains($0.coordinates, margin: 0) }
        let nearest = AroundYou.nearest(feed.friends, here: here ?? frame.center, now: entry.date)
        return GeometryReader { geometry in
            let place = { map.point($0, in: geometry.size) }
            ZStack(alignment: .topLeading) {
                Image(uiImage: map.image).resizable().widgetAccentedRenderingMode(.desaturated).scaledToFill()
                    .frame(width: geometry.size.width, height: geometry.size.height).clipped()
                ForEach(Array(places.filter { frame.contains($0) && place($0).y < geometry.size.height - MapCredit.height - 5 }.enumerated()), id: \.offset) { _, point in
                    Circle().fill(Color.accentColor).frame(width: 9, height: 9)
                        .overlay { Circle().strokeBorder(.white, lineWidth: 1.5) }
                        .position(place(point))
                }
                if let here, frame.contains(here, margin: 0) {
                    PositionDot().position(place(here))
                }
                ForEach(friends.prefix(family == .systemSmall ? 2 : 5)) { friend in
                    Link(destination: AppLinks.path(friend.path)) {
                        FriendAvatar(friend: friend, size: family == .systemSmall ? 26 : 30)
                            .overlay { Circle().strokeBorder(.white, lineWidth: 2) }
                            .shadow(color: .black.opacity(0.3), radius: 2, y: 1)
                    }
                    .position(inside(place(friend.coordinates), geometry.size, inset: 20))
                }
                if let nearest {
                    Text(verbatim: t("platform.widget.around.friendAway", ["name": nearest.friend.name.split(separator: " ").first.map(String.init) ?? nearest.friend.name,
                                                                           "duration": DurationFormat.long(nearest.away)]))
                        .font(.caption.weight(.semibold)).lineLimit(1)
                        .padding(.horizontal, 10).padding(.vertical, 5)
                        .background(renderingMode == .fullColor ? AnyShapeStyle(.regularMaterial) : AnyShapeStyle(.clear), in: .capsule)
                        .padding(10)
                }
                map.credit
            }
            .frame(width: geometry.size.width, height: geometry.size.height)
        }
        .widgetURL(AppLinks.path("/"))
        .containerBackground(.fill.tertiary, for: .widget)
    }
}
