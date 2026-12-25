import Foundation

/// Port of `library-crypto.ts` and `metadata-crypto.ts`: every Library record's key and AAD.
public nonisolated enum LibraryCrypto {
    public static let collectionMetadataContext = "parchment-collection-metadata-v1"

    /// Where a collection's key comes from: the owner's seed, or a key a share handed over.
    public enum KeySource: Sendable {
        case seed(Data)
        case key(Data)

        public func key(collectionId: String, version: Int) -> Data {
            switch self {
            case .seed(let seed): KeyDerivation.collectionKey(seed: seed, collectionId: collectionId, version: version)
            case .key(let key): key
            }
        }
    }

    // MARK: collection metadata

    public static func collectionMetadataAAD(userId: String, collectionId: String) -> AAD {
        AAD(userId: userId, recordType: "collection-metadata", recordId: collectionId, keyContext: collectionMetadataContext)
    }

    /// `plaintext` is the metadata JSON `{name?, description?, icon?, iconPack?, iconColor?, isPublic?}`.
    public static func sealCollectionMetadata(_ plaintext: String, source: KeySource, userId: String, collectionId: String, version: Int = 1,
                                       random: RandomSource = SystemRandom()) throws -> String {
        try CryptoEnvelope.sealString(plaintext, key: source.key(collectionId: collectionId, version: version),
                                      aad: collectionMetadataAAD(userId: userId, collectionId: collectionId), random: random)
    }

    /// Older envelopes were sealed differently, so the first of these that opens wins: the standard AAD,
    /// the per-collection key context, then (owners only) the version 1 key.
    public static func openCollectionMetadata(_ envelope: String, source: KeySource, userId: String, collectionId: String, version: Int = 1) throws -> JSONValue {
        var standard = collectionMetadataAAD(userId: userId, collectionId: collectionId)
        var attempts = [(version, standard)]
        standard.keyContext = "parchment-collection-\(collectionId)"
        attempts.append((version, standard))
        if case .seed = source { attempts.append((1, collectionMetadataAAD(userId: userId, collectionId: collectionId))) }
        var lastError: Error = EnvelopeError.tooShort
        for (attemptVersion, aad) in attempts {
            do {
                return try JSONValue(text: CryptoEnvelope.openString(envelope, key: source.key(collectionId: collectionId, version: attemptVersion), aad: aad))
            } catch {
                lastError = error
            }
        }
        throw lastError
    }

    // MARK: collection points

    public static func pointAAD(ownerUserId: String, collectionId: String, pointId: String) -> AAD {
        AAD(userId: ownerUserId, recordType: "encrypted-point", recordId: pointId, keyContext: "parchment-collection-\(collectionId)")
    }

    public static func sealPoint(_ point: CollectionPoint, pointId: String, source: KeySource, ownerUserId: String, collectionId: String,
                          version: Int = 1, random: RandomSource = SystemRandom()) throws -> String {
        try CryptoEnvelope.sealString(point.json, key: source.key(collectionId: collectionId, version: version),
                                      aad: pointAAD(ownerUserId: ownerUserId, collectionId: collectionId, pointId: pointId), random: random)
    }

    public static func openPoint(_ envelope: String, pointId: String, source: KeySource, ownerUserId: String, collectionId: String,
                          version: Int = 1) throws -> CollectionPoint {
        let text = try CryptoEnvelope.openString(envelope, key: source.key(collectionId: collectionId, version: version),
                                                 aad: pointAAD(ownerUserId: ownerUserId, collectionId: collectionId, pointId: pointId))
        return CollectionPoint(json: try JSONValue(text: text))
    }

    // MARK: sealed records

    /// Routes, canvases and trips: a key per record through the collection key function.
    public enum Record: String, CaseIterable, Sendable {
        case routeMetadata = "route-metadata", routeBody = "route-body"
        case canvasMetadata = "canvas-metadata", canvasBody = "canvas-body"
        case tripMetadata = "trip-metadata", tripBody = "trip-body"

        public var keyPrefix: String {
            switch self {
            case .routeMetadata: "route"
            case .routeBody: "route-body"
            case .canvasMetadata: "canvas"
            case .canvasBody: "canvas-body"
            case .tripMetadata: "trip"
            case .tripBody: "trip-body"
            }
        }

        public var keyContext: String { "parchment-\(rawValue)-v1" }
    }

    public static func sealRecord(_ record: Record, plaintext: String, seed: Data, userId: String, id: String,
                           random: RandomSource = SystemRandom()) throws -> String {
        try CryptoEnvelope.sealString(plaintext, key: recordKey(record, seed: seed, id: id), aad: recordAAD(record, userId: userId, id: id),
                                      random: random)
    }

    public static func openRecord(_ record: Record, envelope: String, seed: Data, userId: String, id: String) throws -> JSONValue {
        try JSONValue(text: CryptoEnvelope.openString(envelope, key: recordKey(record, seed: seed, id: id), aad: recordAAD(record, userId: userId, id: id)))
    }

    /// The same plaintext under another seed's key, for a key rotation.
    public static func resealRecord(_ record: Record, envelope: String, oldSeed: Data, newSeed: Data, userId: String, id: String,
                             random: RandomSource = SystemRandom()) throws -> String {
        let aad = recordAAD(record, userId: userId, id: id)
        let plaintext = try CryptoEnvelope.openString(envelope, key: recordKey(record, seed: oldSeed, id: id), aad: aad)
        return try CryptoEnvelope.sealString(plaintext, key: recordKey(record, seed: newSeed, id: id), aad: aad, random: random)
    }

    private static func recordKey(_ record: Record, seed: Data, id: String) -> Data {
        KeyDerivation.collectionKey(seed: seed, collectionId: "\(record.keyPrefix):\(id)")
    }

    private static func recordAAD(_ record: Record, userId: String, id: String) -> AAD {
        AAD(userId: userId, recordType: record.rawValue, recordId: id, keyContext: record.keyContext)
    }

    // MARK: personal blobs and user metadata

    public static func personalBlobAAD(userId: String, blobType: String) -> AAD {
        AAD(userId: userId, recordType: "personal-blob", recordId: blobType, keyContext: KeyDerivation.personalContext)
    }

    public static func metadataFieldAAD(userId: String, fieldName: String) -> AAD {
        AAD(userId: userId, recordType: "user-metadata", recordId: fieldName, keyContext: KeyDerivation.metadataContext)
    }
}

/// A place in a private collection, as its envelope holds it.
public nonisolated struct CollectionPoint: Equatable, Sendable {
    public var externalIds: [String: JSONValue]
    public var name: String
    public var address: String?
    public var lat: Double
    public var lng: Double
    public var icon: String
    public var iconPack: String
    public var iconColor: String
    public var frequentType: String?

    /// Missing fields take the web's defaults.
    public init(json: JSONValue) {
        externalIds = json["externalIds"]?.objectValue ?? [:]
        name = json["name"]?.stringValue ?? ""
        address = json["address"]?.stringValue
        lat = json["lat"]?.numberValue ?? 0
        lng = json["lng"]?.numberValue ?? 0
        icon = json["icon"]?.stringValue ?? "map-pin"
        iconPack = json["iconPack"]?.stringValue ?? "lucide"
        iconColor = json["iconColor"]?.stringValue ?? "#F43F5E"
        frequentType = json["frequentType"]?.stringValue
    }

    /// In the web's field order, with `address` and `frequentType` as `null` when absent.
    public var json: String {
        JSONText.object([
            ("externalIds", .object(externalIds)), ("name", .string(name)), ("address", address.map(JSONValue.string) ?? .null),
            ("lat", .number(lat)), ("lng", .number(lng)), ("icon", .string(icon)), ("iconPack", .string(iconPack)),
            ("iconColor", .string(iconColor)), ("frequentType", frequentType.map(JSONValue.string) ?? .null),
        ])
    }
}
