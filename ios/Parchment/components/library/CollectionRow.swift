import ParchmentKit
import SwiftUI

/// `CollectionCard.vue` as a compact list row, with the collection menu behind More, a long press, and swipes.
struct CollectionRow: View {
    let collection: Collection
    var isLastSaved = false
    var actions: CollectionActions

    /// The friend who shared it, shown only when they are a friend.
    private var sharer: Friendship? {
        guard !collection.isMine, let handle = collection["senderHandle"]?.stringValue else { return nil }
        return FriendsStore.shared.friend(handle: handle)
    }

    var body: some View {
        HStack(spacing: 12) {
            BadgedIcon(look: CollectionDisplay.icon(collection), size: .md) {
                if isLastSaved {
                    Image(systemName: "clock.fill")
                        .font(.system(size: 9, weight: .bold))
                        .foregroundStyle(.secondary)
                        .padding(2)
                        .background(Color(.systemBackground), in: .circle)
                        .accessibilityLabel(Text("library.entities.collections.lastSaved"))
                }
            }
            .overlay(alignment: .bottomTrailing) {
                if let sender = sharer {
                    RemoteAvatar(url: sender.pictureURL(server: AuthStore.shared.server), initials: sender.initials, size: 16)
                        .padding(1.5)
                        .background(Color(.systemBackground), in: .circle)
                        .offset(x: 5, y: 5)
                        .accessibilityHidden(false)
                        .accessibilityLabel(Text(t("library.entities.collections.sharedBy", ["name": sender.displayName])))
                }
            }
            VStack(alignment: .leading, spacing: 2) {
                HStack(spacing: 4) {
                    Text(verbatim: CollectionDisplay.title(collection))
                        .font(.body.weight(.medium))
                        .lineLimit(1)
                    if collection.isPrivate && !collection.locked {
                        Image(systemName: "lock.fill")
                            .scaledFont(12, relativeTo: .caption)
                            .foregroundStyle(.secondary)
                            .accessibilityLabel(Text("library.privacy.schemes.user-e2ee.title"))
                    }
                }
                if let description = collection.description?.nilIfEmpty, !collection.locked {
                    Text(verbatim: description)
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                        .lineLimit(2)
                }
            }
            Spacer(minLength: 0)
            Menu {
                CollectionMenuItems(collection: collection, actions: actions)
            } label: {
                Image(systemName: "ellipsis")
                    .frame(width: 32, height: 32)
                    .contentShape(.rect)
            }
            .buttonStyle(.borderless)
            .foregroundStyle(.secondary)
            .accessibilityLabel(Text("general.more"))
        }
        .frame(minHeight: 44)
        .contentShape(.rect)
        .contextMenu { CollectionMenuItems(collection: collection, actions: actions) }
        .swipeActions(edge: .trailing, allowsFullSwipe: false) {
            if collection.isMine {
                Button("general.delete", systemImage: "trash", role: .destructive) { actions.confirmDelete(collection) }
            }
            Button(collection.isArchived ? "general.unarchive" : "general.archive",
                   systemImage: collection.isArchived ? "tray.and.arrow.up" : "archivebox") {
                actions.setArchived(collection, !collection.isArchived)
            }
            .tint(.indigo)
        }
    }
}

/// `CollectionContextMenu.vue`. Viewers see neither Edit nor Delete.
struct CollectionMenuItems: View {
    let collection: Collection
    let actions: CollectionActions

    var body: some View {
        OpenInNewWindowButton(route: .collection(id: collection.id))
        if !collection.locked && collection.canWrite {
            Button("general.edit", systemImage: "pencil") { actions.edit(collection) }
        }
        if CollectionActions.canShare(collection) {
            Button("general.share", systemImage: "person.crop.circle.badge.plus") { actions.share(collection) }
        }
        Button(collection.isArchived ? "general.unarchive" : "general.archive",
               systemImage: collection.isArchived ? "tray.and.arrow.up" : "archivebox") {
            actions.setArchived(collection, !collection.isArchived)
        }
        if collection.isMine {
            Divider()
            Button("general.delete", systemImage: "trash", role: .destructive) { actions.confirmDelete(collection) }
        }
    }
}
