import ParchmentKit
import SwiftUI

/// `FriendKeysUnreadableAlert.vue` as a section: the saved keys won't open, so nothing is shared until the user
/// retries or starts over.
struct PinsUnreadableSection: View {
    @State private var confirmingReset = false
    @State private var working = false

    private let pins = FriendKeyPinsStore.shared
    private let friends = FriendsStore.shared

    var body: some View {
        Section {
            Label {
                VStack(alignment: .leading, spacing: 2) {
                    Text("friends.pins.unreadableTitle").fontWeight(.semibold)
                    Text("friends.pins.unreadableDescription").font(.footnote).foregroundStyle(.secondary)
                }
            } icon: {
                Image(systemName: "exclamationmark.shield").foregroundStyle(.orange)
            }
            Button("general.retry") { run { await pins.recheck(friends.friends) } }
            Button("friends.pins.reset", role: .destructive) { confirmingReset = true }
        }
        .disabled(working)
        .confirmationDialog(Text("friends.pins.resetTitle"), isPresented: $confirmingReset, titleVisibility: .visible) {
            Button("friends.pins.reset", role: .destructive) { run { await pins.resetAll(friends.friends) } }
        } message: {
            Text("friends.pins.resetDescription")
        }
    }

    private func run(_ work: @escaping () async -> Void) {
        working = true
        Task {
            await work()
            working = false
        }
    }
}

private struct RemoveFriendConfirmation: ViewModifier {
    @Binding var friend: Friendship?
    var onRemoved: () -> Void

    func body(content: Content) -> some View {
        content.confirmationDialog(
            Text(verbatim: t("friends.detail.removeTitle", ["name": friend?.displayName ?? ""])),
            isPresented: Binding(get: { friend != nil }, set: { if !$0 { friend = nil } }),
            titleVisibility: .visible,
            presenting: friend
        ) { friend in
            Button("general.remove", role: .destructive) {
                Task {
                    do {
                        try await FriendsStore.shared.remove(friend)
                        onRemoved()
                    } catch {
                        BannerStore.shared.error(ErrorMessage.describe(error))
                    }
                }
            }
        } message: { _ in
            Text("friends.detail.removeConfirmation")
        }
    }
}

extension View {
    /// `useRemoveFriend`: asks first, then removes with a signed revocation.
    func removeFriendConfirmation(_ friend: Binding<Friendship?>, onRemoved: @escaping () -> Void = {}) -> some View {
        modifier(RemoveFriendConfirmation(friend: friend, onRemoved: onRemoved))
    }
}
