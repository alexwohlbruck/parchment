import Foundation
import ParchmentKit
import Security

/// `location-push.json`: what the Location Push Service Extension and the Notification Service Extension need to answer
/// without the app, sealed under the personal key. The seed it opens with sits in the shared keychain group.
nonisolated struct LocationPushCache: Codable, Equatable, Sendable {
    struct Friend: Codable, Equatable, Sendable {
        var handle: String
        var name: String?
        /// The trusted X25519 key, base64, present only while the user shares with this friend.
        var encryptionKey: String?
    }

    var server: URL
    var userId: String
    var handle: String
    var deviceId: String
    var isPrimary: Bool
    var notifyOnLook: Bool
    var friends: [Friend]

    static let fileName = "location-push.json"
    private static let seedService = "app.parchment.location-push-seed"

    private static func aad(userId: String) -> AAD {
        AAD(userId: userId, recordType: "personal-blob", recordId: "location-push", keyContext: KeyDerivation.personalContext)
    }

    func name(of handle: String) -> String? {
        friends.first { Handle.canonical($0.handle) == Handle.canonical(handle) }?.name?.nilIfEmpty
    }

    // MARK: Storage

    static func write(_ cache: LocationPushCache, seed: Data) throws {
        let plain = try JSONEncoder().encode(cache)
        let sealed = try CryptoEnvelope.seal(plain, key: KeyDerivation.personalKey(seed: seed), aad: aad(userId: cache.userId))
        try AppGroup.write(Data(cache.userId.utf8).base64EncodedData() + Data("\n".utf8) + sealed.base64EncodedData(), to: fileName)
        setSeed(seed)
    }

    static func read() -> LocationPushCache? {
        guard let data = AppGroup.read(fileName), let seed = seed() else { return nil }
        let parts = data.split(separator: UInt8(ascii: "\n"), maxSplits: 1)
        guard parts.count == 2, let user = Data(base64Encoded: Data(parts[0])), let userId = String(data: user, encoding: .utf8),
              let sealed = Data(base64Encoded: Data(parts[1])),
              let plain = try? CryptoEnvelope.open(sealed, key: KeyDerivation.personalKey(seed: seed), aad: aad(userId: userId))
        else { return nil }
        return try? JSONDecoder().decode(LocationPushCache.self, from: plain)
    }

    static func clear() {
        AppGroup.remove(fileName)
        setSeed(nil)
    }

    /// Readable after first unlock, as 20e's background launch already needs it.
    static func seed() -> Data? {
        var query = seedQuery
        query[kSecReturnData as String] = true
        query[kSecMatchLimit as String] = kSecMatchLimitOne
        var result: AnyObject?
        guard SecItemCopyMatching(query as CFDictionary, &result) == errSecSuccess else { return nil }
        return result as? Data
    }

    private static func setSeed(_ seed: Data?) {
        SecItemDelete(seedQuery as CFDictionary)
        guard let seed else { return }
        var item = seedQuery
        item[kSecValueData as String] = seed
        item[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
        SecItemAdd(item as CFDictionary, nil)
    }

    private static var seedQuery: [String: Any] {
        var query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: seedService,
            kSecAttrAccount as String: "seed",
            kSecAttrSynchronizable as String: false,
        ]
        if let group = SharedSessionStore.accessGroup { query[kSecAttrAccessGroup as String] = group }
        return query
    }
}
