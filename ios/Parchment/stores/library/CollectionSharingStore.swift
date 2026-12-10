import Foundation
import Observation
import ParchmentKit

/// The share sheet's work (`ShareDialog.vue`, `useCollectionPrivacy`, `collectionsService.changeScheme`): adding,
/// re-roling and removing people, rotating a private collection's key when someone leaves it, and moving a collection
/// between Shareable and Private. Holds no state of its own; the server is the record of who has access.
@Observable
final class CollectionSharingStore {
    static let shared = CollectionSharingStore()

    enum Failure: LocalizedError, Equatable {
        case identityRequired, missingFriendKey, friendKeysChanged(String), notFriends, createFailed, roleChangeFailed, revokeFailed
        case remainingKeysMissing, switchFailed

        var errorDescription: String? {
            switch self {
            case .identityRequired: String(localized: "sharing.errors.identityRequired")
            case .missingFriendKey: String(localized: "sharing.errors.missingFriendKey")
            case .friendKeysChanged(let name): t("sharing.errors.friendKeysChanged", ["name": name])
            case .notFriends: String(localized: "sharing.errors.notFriends")
            case .createFailed: String(localized: "sharing.errors.createFailed")
            case .roleChangeFailed: String(localized: "sharing.errors.roleChangeFailed")
            case .revokeFailed: String(localized: "sharing.errors.revokeFailed")
            case .remainingKeysMissing: String(localized: "sharing.errors.remainingKeysMissing")
            case .switchFailed: String(localized: "library.privacy.switchFailed")
            }
        }
    }

    @ObservationIgnored private let service: SharingService
    @ObservationIgnored private let collectionsService: CollectionsService
    @ObservationIgnored private let scope: AccountScope
    @ObservationIgnored private let identity: IdentityStore
    @ObservationIgnored private let collections: CollectionsStore
    @ObservationIgnored private let friends: FriendsStore
    @ObservationIgnored private let pins: FriendKeyPinsStore

    init(service: SharingService = SharingService(), collectionsService: CollectionsService = CollectionsService(), scope: AccountScope = .shared,
         identity: IdentityStore = .shared, collections: CollectionsStore = .shared, friends: FriendsStore = .shared,
         pins: FriendKeyPinsStore = .shared) {
        self.service = service
        self.collectionsService = collectionsService
        self.scope = scope
        self.identity = identity
        self.collections = collections
        self.friends = friends
        self.pins = pins
    }

    /// The owner's handle, `alias@server`, or nil before the identity has an alias.
    var ownHandle: String? { identity.handle }

    private var ownDomain: String {
        identity.handle.map(Handle.domain) ?? scope.current?.server.host() ?? ""
    }

    func shares(_ collection: Collection) async throws -> [OutgoingShare] {
        guard let account = scope.current else { throw IdentityStore.Failure.noAccount }
        await friends.loadIfNeeded()
        return try await service.shares(collectionId: collection.id, server: account.server)
    }

    // MARK: people

    /// New people always start as viewers, as on the web.
    func add(_ friend: Friendship, to collection: Collection) async throws {
        guard let account = scope.current, identity.status == .ready, let keys = identity.keys else { throw Failure.identityRequired }
        guard friend.friendEncryptionKey != nil || friend.friendSigningKey != nil else { throw Failure.missingFriendKey }
        guard let trusted = await pins.trustedKeys(friend), let recipientKey = Data(base64Encoded: trusted.encryptionKey) else {
            throw Failure.friendKeysChanged(friend.displayName)
        }
        var share = CollectionShare(collectionId: collection.id, scheme: collection.scheme.rawValue)
        if collection.isPrivate {
            guard let key = collections.key(collection) else { throw Failure.identityRequired }
            share.key = key
            share.keyVersion = collection.metadataKeyVersion
        }
        var federation: ShareRequest.Federation?
        if Handle.isRemote(friend.friendHandle, ourDomain: ownDomain) {
            guard let from = ownHandle else { throw Failure.identityRequired }
            federation = .make(from: from, signingPrivateKey: keys.signingPrivateKey)
        }
        let body = try ShareRequest.body(share: share, ownerPrivateKey: keys.encryptionPrivateKey,
                                         recipient: ShareRecipient(handle: friend.friendHandle, encryptionKey: recipientKey),
                                         role: .viewer, federation: federation)
        do {
            try await service.create(body, server: account.server)
        } catch ApiError.status(403, _) {
            throw Failure.notFriends
        } catch {
            throw Failure.createFailed
        }
    }

    func setRole(_ share: OutgoingShare, _ role: ShareRole) async throws {
        guard let account = scope.current else { throw Failure.roleChangeFailed }
        do { try await service.setRole(share.id, role, server: account.server) } catch { throw Failure.roleChangeFailed }
    }

    /// A shareable collection just drops the row. A private one gets a new key, sealed for everyone left, since the
    /// person removed still holds the old one.
    func remove(_ share: OutgoingShare, from collection: Collection, shares: [OutgoingShare]) async throws {
        guard let account = scope.current else { throw Failure.revokeFailed }
        guard collection.isPrivate else {
            do { try await service.revoke(share.id, server: account.server) } catch { throw Failure.revokeFailed }
            return
        }
        let remaining = shares.filter { $0.id != share.id && $0.isLive }
        let recipients = await trustedRecipients(remaining)
        guard recipients.count == remaining.count else { throw Failure.remainingKeysMissing }
        do {
            try await rotate(collection, recipients: recipients, revoke: [share.recipientHandle], account: account)
        } catch ApiError.status(409, _) {
            await collections.refresh()
            guard let fresh = collections.collection(collection.id) else { throw Failure.revokeFailed }
            do { try await rotate(fresh, recipients: recipients, revoke: [share.recipientHandle], account: account) } catch { throw Failure.revokeFailed }
        } catch let failure as Failure {
            throw failure
        } catch {
            throw Failure.revokeFailed
        }
        await collections.rekeyed(collection.id)
    }

    private func rotate(_ collection: Collection, recipients: [ShareRecipient], revoke: [String], account: AccountSession) async throws {
        let owner = try owner(account)
        let points = try await collectionsService.encryptedPointRows(collection.id, server: account.server)
            .map { CollectionRekey.EncryptedPoint(id: $0.id, encryptedData: $0.encryptedData) }
        let body = try CollectionRekey.rotation(target(collection), owner: owner, points: points, remaining: recipients, revoke: revoke)
        try await service.rotateKey(collection.id, body: body, server: account.server)
    }

    // MARK: privacy

    /// `changeScheme`: the whole collection re-packaged under the other scheme in one request. A 409 means it changed
    /// meanwhile; the list is refetched and the user tries again.
    func switchPrivacy(_ collection: Collection, to scheme: CollectionScheme) async throws {
        guard let account = scope.current else { throw Failure.switchFailed }
        do {
            let owner = try owner(account)
            let shares = try await shares(collection)
            let recipients = await trustedRecipients(shares.filter(\.isLive))
            let metadata = CollectionMetadata(name: collection.name, description: collection.description, icon: collection.icon,
                                              iconPack: collection.row["iconPack"]?.stringValue, iconColor: collection.iconColor)
            let body: JSONValue
            if scheme == .userE2ee {
                guard let (_, bookmarks) = try await collectionsService.fetch(collection.id, server: account.server) else { throw Failure.switchFailed }
                body = try CollectionRekey.toPrivate(target(collection), metadata: metadata, bookmarks: bookmarks, owner: owner,
                                                     recipients: recipients, expectedUpdatedAt: collection.updatedAt.nilIfEmpty)
            } else {
                let points = try await collectionsService.encryptedPointRows(collection.id, server: account.server)
                    .map { CollectionRekey.EncryptedPoint(id: $0.id, encryptedData: $0.encryptedData) }
                body = try CollectionRekey.toShareable(target(collection), metadata: metadata, points: points, owner: owner,
                                                       recipients: recipients, expectedUpdatedAt: collection.updatedAt.nilIfEmpty)
            }
            try await service.changeScheme(collection.id, body: body, server: account.server)
        } catch {
            await collections.refresh()
            throw Failure.switchFailed
        }
        await collections.rekeyed(collection.id)
        await BookmarksStore.shared.refresh()
    }

    // MARK: public link

    func publicLink(_ collection: Collection) -> URL? {
        guard let token = collection["publicToken"]?.stringValue, let account = scope.current else { return nil }
        return PublicLinks.url(.collection, token: token, origin: ServerPreset.webOrigin(for: account.server))
    }

    /// Idempotent on the server: an existing link comes back unchanged.
    func createLink(_ collection: Collection) async throws {
        guard let account = scope.current else { throw IdentityStore.Failure.noAccount }
        let token = try await service.createPublicLink(collectionId: collection.id, server: account.server)
        setToken(collection.id, token)
    }

    func revokeLink(_ collection: Collection) async throws {
        guard let account = scope.current else { throw IdentityStore.Failure.noAccount }
        try await service.revokePublicLink(collectionId: collection.id, server: account.server)
        setToken(collection.id, nil)
    }

    private func setToken(_ id: String, _ token: String?) {
        guard var collection = collections.collection(id) else { return }
        collection.row["publicToken"] = token.map(JSONValue.string) ?? .null
        collections.apply(upsert: collection)
    }

    // MARK: helpers

    private func owner(_ account: AccountSession) throws -> CollectionRekey.Owner {
        guard let keys = identity.keys else { throw Failure.identityRequired }
        return CollectionRekey.Owner(seed: try identity.writableSeed(), userId: account.userId, encryptionPrivateKey: keys.encryptionPrivateKey)
    }

    private func target(_ collection: Collection) -> CollectionRekey.Target {
        CollectionRekey.Target(collectionId: collection.id, version: collection.metadataKeyVersion, metadataEncrypted: collection.metadataEncrypted)
    }

    /// Each share's recipient with their pinned encryption key; anyone without one is left out.
    private func trustedRecipients(_ shares: [OutgoingShare]) async -> [ShareRecipient] {
        await friends.loadIfNeeded()
        var recipients: [ShareRecipient] = []
        for share in shares {
            guard let friend = friends.friend(handle: share.recipientHandle), let trusted = await pins.trustedKeys(friend),
                  let key = Data(base64Encoded: trusted.encryptionKey)
            else { continue }
            recipients.append(ShareRecipient(handle: share.recipientHandle, encryptionKey: key))
        }
        return recipients
    }
}
