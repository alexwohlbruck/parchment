import ParchmentKit
import SwiftUI

/// One friend (31f): where they are, the phone's map of them, and Directions to them.
struct FriendView: View {
    let handle: String

    @State private var contexts = WatchContextStore.shared

    var body: some View {
        TimelineView(.everyMinute) { timeline in
            List {
                if let context = contexts.context, let friend = context.friends.first(where: { $0.handle == handle }) {
                    let row = WatchFriends.rows([friend], here: context.phoneLocation, now: timeline.date).first
                    Label {
                        VStack(alignment: .leading) {
                            Text(verbatim: friend.name)
                                .font(.headline)
                            if let row {
                                Text(verbatim: WatchFriends.line(row, units: context.settings.units, now: timeline.date))
                                    .font(.footnote)
                                    .foregroundStyle(.secondary)
                            }
                        }
                    } icon: {
                        FriendAvatar(friend: friend, relativeTo: .headline, base: 36)
                    }
                    .accessibilityElement(children: .combine)
                    SnapshotImage(request: WatchSnapshotRequest(kind: .friend, key: WatchSnapshotRequest.friendKey(friend.handle),
                                                                pin: friend.coordinates, friend: friend.handle, screen: WatchDevice.screen))
                    if let battery = friend.battery {
                        LabeledContent(t("friends.detail.battery"), value: battery, format: .percent.precision(.fractionLength(0)))
                    }
                    NavigationLink(value: WatchPage.route(WatchDestination(name: friend.name, coordinates: friend.coordinates), subtitle: friend.place)) {
                        Label(t("friends.detail.directions"), systemImage: "arrow.triangle.turn.up.right.diamond.fill")
                    }
                    .handGestureShortcut(.primaryAction)
                }
            }
        }
        .navigationTitle(Text(verbatim: contexts.context?.friends.first { $0.handle == handle }?.name ?? ""))
    }
}
