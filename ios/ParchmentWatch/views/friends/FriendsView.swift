import ParchmentKit
import SwiftUI

/// Friends sharing with the user (31f), nearest first. With 31m's keys the watch decrypts them itself, polling while this
/// screen is open; without them they're the phone's last list, and away from the phone it says so.
struct FriendsView: View {
    @State private var contexts = WatchContextStore.shared
    @State private var link = PhoneLink.shared
    @State private var keys = WatchKeysStore.shared
    @State private var here: Coordinates?

    var body: some View {
        TimelineView(.everyMinute) { timeline in
            List {
                if let context = contexts.context {
                    let rows = WatchFriends.rows(context.friends, here: here ?? context.phoneLocation, now: timeline.date)
                    if rows.isEmpty, link.isReachable || keys.hasKeys {
                        Text(t("platform.widget.friends.none"))
                            .foregroundStyle(.secondary)
                    }
                    ForEach(rows) { row in
                        NavigationLink(value: WatchPage.friend(row.friend.handle)) {
                            Label {
                                VStack(alignment: .leading) {
                                    Text(verbatim: row.friend.name)
                                        .lineLimit(1)
                                    Text(verbatim: WatchFriends.line(row, units: context.settings.units, now: timeline.date))
                                        .font(.footnote)
                                        .foregroundStyle(WatchFriends.isStale(row.friend, now: timeline.date) ? .tertiary : .secondary)
                                        .lineLimit(2)
                                }
                            } icon: {
                                FriendAvatar(friend: row.friend)
                            }
                        }
                        .accessibilityElement(children: .combine)
                    }
                }
                if !link.isReachable, !keys.hasKeys {
                    Text(t("watch.companion.friends"))
                        .foregroundStyle(.secondary)
                }
            }
        }
        .navigationTitle(t("platform.widget.friends.title"))
        .task {
            #if DEBUG
            if LaunchFixture.name != nil { return here = WatchFixture.here }
            #endif
            here = await WatchLocation.shared.here(fallback: contexts.context?.phoneLocation)
        }
        .task(id: keys.hasKeys) {
            while keys.hasKeys, !Task.isCancelled {
                await keys.refreshFriends()
                try? await Task.sleep(for: WatchKeysStore.friendsPoll)
            }
        }
    }
}
