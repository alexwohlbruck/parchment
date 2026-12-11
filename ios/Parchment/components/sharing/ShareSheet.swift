import ParchmentKit
import SwiftUI

/// `ShareDialog.vue`: add friends, change their role or remove them, the collection's privacy, and its public link.
/// The list is read from the server every time the sheet opens.
struct ShareSheet: View {
    let collectionId: String

    @Environment(\.dismiss) private var dismiss
    @State private var query = ""
    @State private var shares: [OutgoingShare] = []
    @State private var loading = false
    @State private var mutating = false
    @State private var rotating = false
    @State private var switchTarget: CollectionScheme?

    private let sharing = CollectionSharingStore.shared
    private let collections = CollectionsStore.shared
    private let friends = FriendsStore.shared
    private let identity = IdentityStore.shared
    private let auth = AuthStore.shared
    private let banners = BannerStore.shared
    @Environment(Router.self) private var router

    private var collection: Collection? { collections.collection(collectionId) }

    var body: some View {
        NavigationStack {
            Form {
                if let collection {
                    addSection(collection)
                    peopleSection(collection)
                    PrivacySection(scheme: collection.scheme, hasIdentity: identity.status == .ready, readonly: !collection.isMine,
                                   disabled: mutating) { switchTarget = $0 }
                    if collection.isMine { GeneralAccessSection(collection: collection) }
                }
            }
            .disabled(rotating)
            .overlay { if rotating { ProgressView().controlSize(.large) } }
            .navigationTitle(title)
            .navigationBarTitleDisplayMode(.inline)
            .accessibilityHint(Text("sharing.description"))
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("general.done") { dismiss() }
                }
            }
        }
        .interactiveDismissDisabled(rotating)
        .privacySwitchConfirmation(.collection, target: $switchTarget) { scheme in
            guard let collection else { return }
            try await sharing.switchPrivacy(collection, to: scheme)
        } completed: {
            dismiss()
        }
        .task { await refresh() }
    }

    private var title: String {
        let name = collection.map(CollectionDisplay.title) ?? String(localized: "library.entities.collections.untitled")
        return t("sharing.title", ["name": name])
    }

    // MARK: add people

    private func addSection(_ collection: Collection) -> some View {
        Section {
            TextField("sharing.searchPlaceholder", text: $query)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
            if !query.trimmingCharacters(in: .whitespaces).isEmpty {
                let matches = ShareSearch.matches(friends.friends, query: query, excluding: shares.map(\.recipientHandle))
                if matches.isEmpty {
                    Text("sharing.noFriendsMatch").foregroundStyle(.secondary)
                } else {
                    ForEach(matches) { friend in
                        HStack(spacing: 12) {
                            RemoteAvatar(url: friend.pictureURL(server: auth.server), initials: friend.initials, size: 28)
                            nameStack(friend.displayName, friend.friendHandle)
                            Spacer(minLength: 0)
                            Button("sharing.addAction") { add(friend, to: collection) }
                                .buttonStyle(.bordered)
                                .controlSize(.small)
                                .disabled(mutating)
                        }
                    }
                }
            }
        }
    }

    // MARK: people with access

    private func peopleSection(_ collection: Collection) -> some View {
        Section {
            ownerRow
            ForEach(shares) { share in
                shareRow(share, collection: collection)
            }
        } header: {
            HStack {
                Text("sharing.peopleWithAccess")
                if loading { ProgressView().controlSize(.mini) }
            }
        }
    }

    private var ownerRow: some View {
        HStack(spacing: 12) {
            Avatar(image: auth.picture, initials: auth.me?.initials ?? "", size: 36)
            nameStack(ownerName, identity.handle ?? String(localized: "sharing.owner.identityIncomplete"))
            Spacer(minLength: 0)
            Text("sharing.role.owner").foregroundStyle(.secondary)
        }
    }

    private var ownerName: String {
        guard let me = auth.me else { return "" }
        let full = [me.firstName, me.lastName].compactMap { $0?.nilIfEmpty }.joined(separator: " ")
        return full.isEmpty ? (me.alias ?? me.id) : full
    }

    private func shareRow(_ share: OutgoingShare, collection: Collection) -> some View {
        let friend = friends.friend(handle: share.recipientHandle)
        let name = friend?.displayName ?? Handle.alias(of: share.recipientHandle)
        return HStack(spacing: 12) {
            RemoteAvatar(url: friend?.pictureURL(server: auth.server), initials: Friendship.initials(name), size: 36)
            nameStack(name, share.recipientHandle)
            Spacer(minLength: 0)
            Picker(selection: Binding(get: { share.role }, set: { setRole(share, $0) })) {
                Text("sharing.role.viewer").tag(ShareRole.viewer)
                Text("sharing.role.editor").tag(ShareRole.editor)
            } label: {
                EmptyView()
            }
            .pickerStyle(.menu)
            .labelsHidden()
            .fixedSize()
            Button { remove(share, from: collection) } label: {
                Image(systemName: "minus.circle")
            }
            .buttonStyle(.borderless)
            .foregroundStyle(.red)
            .accessibilityLabel(Text(t("sharing.removeAction", ["name": name])))
        }
        .disabled(mutating)
        .swipeActions(edge: .trailing, allowsFullSwipe: false) {
            Button(t("sharing.removeAction", ["name": name]), systemImage: "person.badge.minus", role: .destructive) {
                remove(share, from: collection)
            }
        }
    }

    private func nameStack(_ name: String, _ subtitle: String) -> some View {
        VStack(alignment: .leading, spacing: 1) {
            Text(verbatim: name).lineLimit(1)
            Text(verbatim: subtitle)
                .font(.footnote)
                .foregroundStyle(.secondary)
                .lineLimit(1)
        }
    }

    // MARK: actions

    private func refresh() async {
        guard let collection else { return }
        loading = true
        defer { loading = false }
        do {
            shares = try await sharing.shares(collection)
        } catch {
            banners.error(String(localized: "sharing.errors.loadFailed"))
        }
    }

    private func add(_ friend: Friendship, to collection: Collection) {
        run {
            try await sharing.add(friend, to: collection)
            query = ""
        }
    }

    private func setRole(_ share: OutgoingShare, _ role: ShareRole) {
        guard share.role != role else { return }
        run { try await sharing.setRole(share, role) }
    }

    private func remove(_ share: OutgoingShare, from collection: Collection) {
        rotating = collection.isPrivate
        run {
            defer { rotating = false }
            try await sharing.remove(share, from: collection, shares: shares)
        }
    }

    /// Every change refetches the list afterwards, whether it worked or not.
    private func run(_ work: @escaping () async throws -> Void) {
        mutating = true
        Task {
            do {
                try await work()
            } catch CollectionSharingStore.Failure.identityRequired {
                banners.show(String(localized: "sharing.errors.identityRequired"), systemImage: "exclamationmark.triangle.fill",
                             actions: [.init(title: String(localized: "notifications.manageIdentity")) { [router] in
                                 dismiss()
                                 router.push(.account())
                             }])
            } catch {
                banners.error((error as? LocalizedError)?.errorDescription ?? String(localized: "sharing.errors.createFailed"))
            }
            await refresh()
            mutating = false
        }
    }
}
