import SwiftUI

/// `FriendCard.vue`'s top line: the avatar, name, handle and, when they share with the user, how fresh their location is.
struct FriendRow: View {
    let friend: Friendship
    var location: FriendLocationsStore.Entry?
    var now: Date = .now

    var body: some View {
        HStack(spacing: 12) {
            RemoteAvatar(url: friend.pictureURL(server: AuthStore.shared.server), initials: friend.initials, size: 40)
            VStack(alignment: .leading, spacing: 1) {
                Text(verbatim: friend.displayName)
                    .lineLimit(1)
                Text(verbatim: friend.friendHandle)
                    .font(.footnote)
                    .foregroundStyle(.secondary)
                    .lineLimit(1)
                if friend.isOnRequest {
                    Label("friends.looks.tapToSee", systemImage: "eye")
                        .labelStyle(.compactIcon)
                        .font(.caption)
                        .foregroundStyle(.secondary)
                } else if let location {
                    FreshnessLine(stale: location.isStale(now: now), text: TimeAgo.format(location.updatedAt, now: now))
                }
            }
        }
        .padding(.vertical, 2)
        .accessibilityElement(children: .combine)
    }
}

private extension LabelStyle where Self == CompactIconLabelStyle {
    static var compactIcon: CompactIconLabelStyle { CompactIconLabelStyle() }
}

struct CompactIconLabelStyle: LabelStyle {
    func makeBody(configuration: Configuration) -> some View {
        HStack(spacing: 4) {
            configuration.icon
            configuration.title
        }
    }
}

/// A dot, green while fresh, then the time ago.
struct FreshnessLine: View {
    let stale: Bool
    let text: String

    var body: some View {
        HStack(spacing: 5) {
            Circle()
                .fill(stale ? AnyShapeStyle(.tertiary) : AnyShapeStyle(Color.green))
                .frame(width: 6, height: 6)
            Text(verbatim: text)
        }
        .font(.caption)
        .foregroundStyle(.secondary)
    }
}
