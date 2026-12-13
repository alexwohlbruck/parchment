import CryptoKit
import Foundation
import Security

/// Where the watch's secrets live; the Keychain on a watch, memory in tests.
public nonisolated protocol WatchSecretStorage: Sendable {
    func read(_ account: String) -> Data?
    func write(_ data: Data, _ account: String) throws
    func delete(_ account: String)
}

/// The watch's own Keychain, readable only while a passcode is set and never synced or backed up: removing the passcode
/// removes the keys.
public nonisolated struct KeychainWatchSecrets: WatchSecretStorage {
    static let service = "app.parchment.watch-keys"

    public enum Failure: Error, Equatable { case status(OSStatus) }

    public init() {}

    /// Simulators can't set a passcode, so there the keys need only an unlocked device.
    #if targetEnvironment(simulator)
    static var accessible: CFString { kSecAttrAccessibleWhenUnlockedThisDeviceOnly }
    #else
    static var accessible: CFString { kSecAttrAccessibleWhenPasscodeSetThisDeviceOnly }
    #endif

    public func read(_ account: String) -> Data? {
        var query = query(account)
        query[kSecReturnData as String] = true
        query[kSecMatchLimit as String] = kSecMatchLimitOne
        var result: AnyObject?
        guard SecItemCopyMatching(query as CFDictionary, &result) == errSecSuccess else { return nil }
        return result as? Data
    }

    public func write(_ data: Data, _ account: String) throws {
        delete(account)
        var item = query(account)
        item[kSecValueData as String] = data
        item[kSecAttrAccessible as String] = Self.accessible
        let status = SecItemAdd(item as CFDictionary, nil)
        guard status == errSecSuccess else { throw Failure.status(status) }
    }

    public func delete(_ account: String) {
        SecItemDelete(query(account) as CFDictionary)
    }

    private func query(_ account: String) -> [String: Any] {
        [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: Self.service,
            kSecAttrAccount as String: account,
            kSecAttrSynchronizable as String: false,
        ]
    }
}

/// The watch's half of 31m: a link key the phone seals bundles to, and the bundle once opened. A wipe drops both, so a
/// bundle sealed before it can't be opened after.
public nonisolated final class WatchKeyVault: @unchecked Sendable {
    static let linkAccount = "link-key"
    static let bundleAccount = "bundle"

    private let storage: WatchSecretStorage
    private let random: RandomSource
    private let lock = NSLock()

    public init(storage: WatchSecretStorage = KeychainWatchSecrets(), random: RandomSource = SystemRandom()) {
        self.storage = storage
        self.random = random
    }

    /// The public half the watch announces in its hello; nil when the watch can't keep secrets (no passcode).
    public func linkPublicKey() -> Data? {
        lock.withLock {
            guard let key = try? linkPrivateKey(create: true) else { return nil }
            return try? FriendEncryption.publicKey(encryptionPrivateKey: key)
        }
    }

    public var bundle: WatchKeyBundle? {
        lock.withLock { storage.read(Self.bundleAccount).flatMap { try? JSONDecoder().decode(WatchKeyBundle.self, from: $0) } }
    }

    /// Opens the phone's envelope against the published identity keys and keeps the bundle.
    @discardableResult
    public func store(_ envelope: WatchKeyEnvelope, deviceId: String, identitySigningKey: Data, identityEncryptionKey: Data) throws -> WatchKeyBundle {
        try lock.withLock {
            guard let receiver = try linkPrivateKey(create: false) else { throw WatchKeys.Failure.unreadable }
            let bundle = try WatchKeys.open(envelope, receiverPrivateKey: receiver, deviceId: deviceId, identitySigningKey: identitySigningKey,
                                            identityEncryptionKey: identityEncryptionKey)
            try storage.write(JSONEncoder().encode(bundle), Self.bundleAccount)
            return bundle
        }
    }

    public func wipe() {
        lock.withLock {
            storage.delete(Self.bundleAccount)
            storage.delete(Self.linkAccount)
        }
    }

    private func linkPrivateKey(create: Bool) throws -> Data? {
        if let key = storage.read(Self.linkAccount) { return key }
        guard create else { return nil }
        let key = random.bytes(32)
        try storage.write(key, Self.linkAccount)
        return key
    }
}
