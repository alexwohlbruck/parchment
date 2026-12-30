import Foundation

/// A row of `GET /location/e2ee/friends`.
public nonisolated struct EncryptedFriendLocation: Codable, Equatable, Sendable {
    public var id: String
    public var fromUserId: String
    public var senderHandle: String?
    public var encryptedLocation: String
    public var nonce: String
    public var updatedAt: String

    public init(id: String, fromUserId: String, senderHandle: String?, encryptedLocation: String, nonce: String, updatedAt: String) {
        self.id = id
        self.fromUserId = fromUserId
        self.senderHandle = senderHandle
        self.encryptedLocation = encryptedLocation
        self.nonce = nonce
        self.updatedAt = updatedAt
    }
}

/// A row of `GET /library/collections/:id/encrypted-points`.
public nonisolated struct EncryptedPointRow: Codable, Equatable, Sendable {
    public var id: String
    public var encryptedData: String

    public init(id: String, encryptedData: String) {
        self.id = id
        self.encryptedData = encryptedData
    }
}

/// What the watch opens for itself with 31m's keys: friends' locations, private collections and synced recents.
/// Anything that won't open is left out, never shown as ciphertext.
public nonisolated enum WatchPrivateData {
    public static let placesBlob = "recent-places"

    /// Only friends whose signing key the phone pinned; each location is checked against it before it's opened.
    public static func friends(_ rows: [EncryptedFriendLocation], keys: WatchKeyBundle) -> [WatchContext.Friend] {
        rows.compactMap { row in
            guard let sender = row.senderHandle, let friend = keys.friendKey(sender), let updatedAt = ISODate.parse(row.updatedAt) else { return nil }
            let binding = FriendShare.Binding(sender: friend.handle, recipient: keys.handle, timestamp: row.nonce)
            guard let text = try? FriendShare.decrypt(row.encryptedLocation, encryptionPrivateKey: keys.encryptionPrivateKey,
                                                      senderSigningKey: friend.signingKey, binding: binding),
                  let location = LocationData(json: text)
            else { return nil }
            return WatchContext.Friend(handle: friend.handle, name: friend.name?.nilIfEmpty ?? Handle.alias(of: friend.handle),
                                       coordinates: location.coordinates, accuracy: location.accuracy, updatedAt: updatedAt,
                                       battery: location.battery, avatar: WatchImage.avatarKey(friend.handle))
        }
    }

    /// The name a private collection's sealed metadata holds, under the key for its current version.
    public static func collectionName(_ row: WatchCollectionRow, keys: WatchKeyBundle) -> String? {
        guard let envelope = row.metadataEncrypted, let key = keys.collectionKey(row.id, version: row.metadataKeyVersion ?? 1),
              let metadata = try? LibraryCrypto.openCollectionMetadata(envelope, source: .key(key.key), userId: key.ownerId,
                                                                       collectionId: row.id, version: key.version)
        else { return nil }
        return metadata["name"]?.stringValue?.nilIfEmpty
    }

    public static func places(_ points: [EncryptedPointRow], in row: WatchCollectionRow, keys: WatchKeyBundle) -> [WatchContext.Place] {
        guard let key = keys.collectionKey(row.id, version: row.metadataKeyVersion ?? 1) else { return [] }
        return points.compactMap { point in
            guard let opened = try? LibraryCrypto.openPoint(point.encryptedData, pointId: point.id, source: .key(key.key), ownerUserId: key.ownerId,
                                                            collectionId: row.id, version: key.version)
            else { return nil }
            let coordinates = Coordinates(lat: opened.lat, lng: opened.lng)
            return WatchContext.Place(id: point.id, kind: .saved, name: opened.name, subtitle: opened.address, coordinates: coordinates,
                                      path: path(opened, coordinates))
        }
    }

    /// Private collections the keys open, with their places; unarchived ones with a name and at least one place.
    public static func collections(_ rows: [WatchCollectionRow], points: [String: [EncryptedPointRow]], keys: WatchKeyBundle) -> [WatchCollection] {
        rows.compactMap { row in
            guard row.isPrivate, row.archivedAt == nil, let name = collectionName(row, keys: keys) else { return nil }
            let places = places(points[row.id] ?? [], in: row, keys: keys)
            guard !places.isEmpty else { return nil }
            let handle = row.senderHandle.map(Handle.alias)
            return WatchCollection(id: row.id, name: name, places: places, sharedBy: handle, writable: false)
        }
    }

    /// A personal blob (13d's recents), opened with the personal key.
    public static func blob(_ envelope: String, type: String, keys: WatchKeyBundle) -> JSONValue? {
        guard let text = try? CryptoEnvelope.openString(envelope, key: keys.personalKey,
                                                        aad: LibraryCrypto.personalBlobAAD(userId: keys.userId, blobType: type))
        else { return nil }
        return try? JSONValue(text: text)
    }

    /// 13d's synced places, newest first, as the phone's context sends them: transit lines and places without a point left out.
    public static func recents(_ blob: JSONValue?, limit: Int = WatchRecents.capacity) -> [WatchContext.Recent] {
        let entries = (blob?["entries"]?.arrayValue ?? []).sorted { ($0["at"]?.numberValue ?? 0) > ($1["at"]?.numberValue ?? 0) }
        return Array(entries.compactMap { entry -> WatchContext.Recent? in
            guard let id = entry["id"]?.stringValue, !id.hasPrefix("transit-route/"), let title = entry["title"]?.stringValue,
                  let lat = entry["lat"]?.numberValue, let lng = entry["lng"]?.numberValue
            else { return nil }
            return WatchContext.Recent(kind: .place, title: title, subtitle: entry["subtitle"]?.stringValue, coordinates: Coordinates(lat: lat, lng: lng))
        }.prefix(limit))
    }

    private static func path(_ point: CollectionPoint, _ coordinates: Coordinates) -> String {
        if let osm = point.externalIds["osm"]?.stringValue, osm.contains("/") { return "/place/\(osm)" }
        return "/place/coords/\(coordinates.lat)/\(coordinates.lng)"
    }
}
