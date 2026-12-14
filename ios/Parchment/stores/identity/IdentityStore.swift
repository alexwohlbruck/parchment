import Foundation
import Observation
import ParchmentKit

/// Port of `identity.store.ts`: the seed on this device, the server's identity, and the flows that set up, restore and
/// unlock it. Rotation, device transfer and reset (13i) orchestrate elsewhere and land here through `adoptSeed` and
/// `forgetSeed`.
@Observable
final class IdentityStore: AccountScoped {
    static let shared = IdentityStore()

    static let reminderInterval: TimeInterval = 120 * 24 * 60 * 60

    enum Status: Equatable {
        case loading, unavailable, needsSetup, needsRestore, outOfSync, ready
    }

    /// The banner a passkey sign-in shows while it unlocks the identity with a second tap.
    enum RestoreNotice: Equatable { case restoring, restored, failed }

    enum ImportOutcome: Equatable {
        case restored
        case problem(RecoveryWords.Problem)
        case mismatch
        case failed
    }

    enum EnrollOutcome: Equatable {
        case recoveryOn
        /// Added for sign-in only: the authenticator gave no PRF output.
        case prfUnavailable
        case uploadFailed
    }

    enum Failure: LocalizedError {
        case noAccount, noSeed

        var errorDescription: String? { String(localized: "settings.identity.recoveryKey.setup.failedFallback") }
    }

    private(set) var identity: Identity?
    private(set) var isLoading = false
    private(set) var unavailable = false
    private(set) var keys: IdentityKeys?
    private(set) var isStale = false
    private(set) var pendingWords: [String]?
    private(set) var slotCredentialIds: Set<String> = []
    private(set) var slotsLoaded = false
    private(set) var recoveryWordsSavedFor: String?
    private(set) var recoveryWordsRemindAfter: Date?
    var restoreNotice: RestoreNotice?

    @ObservationIgnored private var seed: Data? {
        didSet { if seed != nil, oldValue == nil { DevicesStore.shared.identityReady() } }
    }
    @ObservationIgnored private var pendingSeed: Data?
    @ObservationIgnored private var pendingKeys: IdentityKeys?
    @ObservationIgnored private var account: AccountSession?
    @ObservationIgnored private var queuedUnlock: PrfAssertion?
    @ObservationIgnored private var initializing: Task<Void, Never>?
    /// `app.security` adopted before the account's own values loaded, kept until `open` can store it.
    @ObservationIgnored private var adoptedSecurity: JSONValue??
    @ObservationIgnored private var securityLoaded = false
    @ObservationIgnored private let seeds: SeedStorage
    @ObservationIgnored private let service: IdentityService
    @ObservationIgnored private let slots: PasskeySlotService
    @ObservationIgnored private let blobs: PersonalBlobService
    @ObservationIgnored private let auth: AuthService
    @ObservationIgnored private let authorization = PasskeyAuthorization()
    @ObservationIgnored private let now: () -> Date

    private enum Key {
        static let identity = "identity"
        static let savedFor = "app.security.recoveryWordsSavedFor"
        static let remindAfter = "app.security.recoveryWordsRemindAfter"
    }

    /// `app.security`'s fields, as the account syncs them.
    private enum SecurityField {
        static let savedFor = "recoveryWordsSavedFor"
        static let remindAfter = "recoveryWordsRemindAfter"
    }

    init(seeds: SeedStorage = SeedStorage(), service: IdentityService = IdentityService(), slots: PasskeySlotService = PasskeySlotService(),
         blobs: PersonalBlobService = PersonalBlobService(), auth: AuthService = AuthService(), now: @escaping () -> Date = Date.init) {
        self.seeds = seeds
        self.service = service
        self.slots = slots
        self.blobs = blobs
        self.auth = auth
        self.now = now
    }

    var status: Status {
        if isStale { return .outOfSync }
        guard let identity else {
            if keys != nil { return .ready }
            return unavailable && !isLoading ? .unavailable : .loading
        }
        if identity.signingKey == nil { return .needsSetup }
        return keys == nil ? .needsRestore : .ready
    }

    var handle: String? { identity?.handle }
    var alias: String? { handle.map(Handle.alias) }
    var hasRecoverySlots: Bool { !slotCredentialIds.isEmpty }

    /// Every phase reads the seed through here. Out of sync it still returns it, so what still opens stays
    /// readable; writes go through `writableSeed`.
    var readableSeed: Data? { seed }

    func writableSeed() throws -> Data {
        if isStale { throw PersonalBlobService.Failure.outOfSync }
        guard let seed else { throw Failure.noSeed }
        return seed
    }

    var recoveryWords: [String]? { seed.map(RecoveryWords.words) }

    /// Whether the words were confirmed for the keys the server has now.
    var hasSavedRecoveryWords: Bool {
        guard let current = identity?.signingKey ?? keys?.signingPublicKeyBase64 else { return false }
        return recoveryWordsSavedFor == current
    }

    var isReminderDue: Bool {
        status == .ready && !isLoading && !hasSavedRecoveryWords && (recoveryWordsRemindAfter.map { $0 <= now() } ?? true)
    }

    // MARK: lifecycle

    func open(_ account: AccountSession) async {
        self.account = account
        seed = seeds.load(accountId: account.accountId)
        keys = seed.flatMap { try? KeyDerivation.keys(seed: $0) }
        identity = try? await account.database.document(Key.identity, as: Identity.self)
        recoveryWordsSavedFor = try? await account.database.setting(Key.savedFor)
        recoveryWordsRemindAfter = (try? await account.database.setting(Key.remindAfter)).flatMap(Self.storedDate)
        securityLoaded = true
        if let adopted = adoptedSecurity { adoptSecurity(adopted) }
        #if DEBUG
        if let fixture = LaunchOptions.fixtureSeed {
            seed = fixture
            keys = try? KeyDerivation.keys(seed: fixture)
            if identity == nil { identity = try? await service.identity(server: account.server) }
            return
        }
        #endif
        initializing = Task { await initialize(account) }
    }

    /// Returns once the open's check against the server has finished.
    func initialized() async {
        await initializing?.value
    }

    func close() {
        initializing?.cancel()
        initializing = nil
        account = nil
        seed = nil
        keys = nil
        identity = nil
        isStale = false
        unavailable = false
        isLoading = false
        slotCredentialIds = []
        slotsLoaded = false
        recoveryWordsSavedFor = nil
        recoveryWordsRemindAfter = nil
        adoptedSecurity = nil
        securityLoaded = false
        cancelSetup()
        blobs.resetKeyVersion()
    }

    /// The next account to open unlocks with this assertion (`autoUnlockAfterSignIn`).
    func queueAutoUnlock(_ assertion: PrfAssertion) {
        queuedUnlock = assertion
    }

    /// At open, online or not: a revoked seed goes, then the local keys are checked against the server's
    /// (`verifyAndSyncKeys`). The server's keys are never overwritten.
    private func initialize(_ account: AccountSession) async {
        isLoading = true
        defer { if isCurrent(account) { isLoading = false } }
        if seed != nil, await seeds.checkRevoked(account: account), isCurrent(account) {
            seed = nil
            keys = nil
        }
        guard await refresh(account), let keys, let identity else { return finishOpening(account) }
        if identity.signingKey == keys.signingPublicKeyBase64, identity.encryptionKey == keys.encryptionPublicKeyBase64 {
            isStale = false
        } else if identity.signingKey == nil || identity.encryptionKey == nil {
            if (try? await service.registerKeys(keys, server: account.server)) != nil { await refresh(account) }
        } else {
            isStale = true
        }
        finishOpening(account)
    }

    private func finishOpening(_ account: AccountSession) {
        guard isCurrent(account), let assertion = queuedUnlock else { return }
        queuedUnlock = nil
        Task { await autoUnlock(prefetched: assertion, account: account) }
    }

    @discardableResult
    func refresh() async -> Bool {
        guard let account else { return false }
        return await refresh(account)
    }

    @discardableResult
    private func refresh(_ account: AccountSession) async -> Bool {
        blobs.resetKeyVersion()
        do {
            let fresh = try await service.identity(server: account.server)
            guard isCurrent(account) else { return false }
            identity = fresh
            unavailable = false
            try? await account.database.setDocument(Key.identity, fresh)
            return true
        } catch {
            if isCurrent(account) { unavailable = true }
            return false
        }
    }

    // MARK: setting up

    func startSetup(random: RandomSource = SystemRandom()) {
        let seed = KeyDerivation.generateSeed(random: random)
        pendingSeed = seed
        pendingKeys = try? KeyDerivation.keys(seed: seed)
        pendingWords = RecoveryWords.words(seed: seed)
    }

    func cancelSetup() {
        pendingSeed = nil
        pendingKeys = nil
        pendingWords = nil
    }

    /// Registers the keys, then keeps the seed. A 409 means the account already has keys.
    func completeSetup(checked: Bool) async throws {
        guard let account, let seed = pendingSeed, let keys = pendingKeys else { throw Failure.noAccount }
        try await service.registerKeys(keys, server: account.server)
        try await seeds.store(seed, account: account)
        guard isCurrent(account) else { return }
        self.seed = seed
        self.keys = keys
        isStale = false
        await refresh(account)
        if checked { markRecoveryWordsSaved() }
        cancelSetup()
    }

    // MARK: restoring

    func importRecoveryWords(_ text: String) async -> ImportOutcome {
        guard let account else { return .failed }
        let seed: Data
        do {
            seed = try RecoveryWords.parse(text)
        } catch let problem as RecoveryWords.Problem {
            return .problem(problem)
        } catch {
            return .failed
        }
        isLoading = true
        defer { isLoading = false }
        do {
            let keys = try KeyDerivation.keys(seed: seed)
            let server = try await service.identity(server: account.server)
            if let signingKey = server.signingKey, signingKey != keys.signingPublicKeyBase64 { return .mismatch }
            try await seeds.store(seed, account: account)
            if server.signingKey == nil { try await service.registerKeys(keys, server: account.server) }
            guard isCurrent(account) else { return .failed }
            self.seed = seed
            self.keys = keys
            isStale = false
            await refresh(account)
            markRecoveryWordsSaved()
            return .restored
        } catch {
            return .failed
        }
    }

    /// `unlockSeedWithPasskey`. Throws `PasskeyError.cancelled` when the user backs out.
    func unlockWithPasskey(prefetched: PrfAssertion? = nil) async throws {
        guard let account else { throw Failure.noAccount }
        isLoading = true
        defer { isLoading = false }
        let seed = try await slots.unlock(server: account.server, userId: account.userId, prefetched: prefetched) {
            try await auth.assertForPrf(using: authorization)
        }
        try await seeds.store(seed, account: account)
        guard isCurrent(account) else { return }
        self.seed = seed
        keys = try KeyDerivation.keys(seed: seed)
        isStale = false
        await refresh(account)
    }

    /// After a passkey sign-in on a device without the seed: unlock straight away when the account has
    /// slots, in the same tap when the sign-in carried a PRF output.
    private func autoUnlock(prefetched: PrfAssertion, account: AccountSession) async {
        guard seed == nil, identity?.signingKey != nil else { return }
        await refreshSlots()
        guard isCurrent(account), hasRecoverySlots else { return }
        let secondTap = prefetched.prfOutput == nil
        if secondTap {
            try? await Task.sleep(for: .milliseconds(250))
            restoreNotice = .restoring
        }
        do {
            try await unlockWithPasskey(prefetched: secondTap ? nil : prefetched)
            restoreNotice = secondTap ? .restored : nil
        } catch PasskeyError.cancelled {
            restoreNotice = nil
        } catch {
            restoreNotice = .failed
        }
    }

    // MARK: changing the seed (13i)

    /// Keeps a seed the server already holds the keys for: a rotation's new one, or one handed over by another device.
    func adoptSeed(_ seed: Data) async throws {
        guard let account else { throw Failure.noAccount }
        let keys = try KeyDerivation.keys(seed: seed)
        try await seeds.store(seed, account: account)
        guard isCurrent(account) else { return }
        self.seed = seed
        self.keys = keys
        isStale = false
        await refresh(account)
        await refreshSlots()
    }

    /// After a rotation committed but this device couldn't keep the new seed: the server is right, so read out of sync.
    func checkAgainstServer() async {
        guard let account, await refresh(account), let identity, let keys else { return }
        isStale = identity.signingKey != keys.signingPublicKeyBase64
    }

    /// After a reset: the seed is gone here and on the server, so the identity needs setting up again.
    func forgetSeed() async {
        guard let account else { return }
        seeds.clear(accountId: account.accountId)
        seed = nil
        keys = nil
        isStale = false
        slotCredentialIds = []
        await refresh(account)
    }

    /// One PRF assertion of that passkey, for re-sealing its slot.
    func assertPrf(credentialId: String) async throws -> Data? {
        try await auth.assertForPrf(credentialId: credentialId, using: authorization).prfOutput
    }

    /// A passkey assertion with options the server issued, for proving it's you before a reset.
    func assertPasskey(_ options: WebAuthn.RequestOptions) async throws -> WebAuthn.AuthenticationCredential {
        try await auth.assertion(options, using: authorization)
    }

    // MARK: passkey slots

    func refreshSlots() async {
        guard let account, let fetched = try? await slots.slots(server: account.server), isCurrent(account) else { return }
        slotCredentialIds = Set(fetched.map(\.credentialId))
        slotsLoaded = true
    }

    /// Registers a passkey named after the device and gives it a slot (`enrollPasskeySlot`). When the
    /// registration returned no PRF output, `onSecondTap` runs before asserting the new passkey once.
    func addPasskey(onSecondTap: () -> Void) async throws -> (Passkey, EnrollOutcome) {
        guard let account else { throw Failure.noAccount }
        let (passkey, registered) = try await auth.registerPasskey(using: authorization)
        var prfOutput = registered
        if prfOutput == nil {
            onSecondTap()
            prfOutput = try? await auth.assertForPrf(credentialId: passkey.id, using: authorization).prfOutput
        }
        guard let prfOutput else { return (passkey, .prfUnavailable) }
        return (passkey, await enroll(credentialId: passkey.id, prfOutput: prfOutput, account: account))
    }

    /// Turns on recovery for a passkey the user already has (`enrollExistingPasskeyAsSlot`).
    func turnOnRecovery(credentialId: String) async throws -> EnrollOutcome {
        guard let account else { throw Failure.noAccount }
        guard let prfOutput = try await auth.assertForPrf(credentialId: credentialId, using: authorization).prfOutput else {
            return .prfUnavailable
        }
        return await enroll(credentialId: credentialId, prfOutput: prfOutput, account: account)
    }

    private func enroll(credentialId: String, prfOutput: Data, account: AccountSession) async -> EnrollOutcome {
        guard let seed, let keys, !isStale else { return .uploadFailed }
        do {
            let slot = try PasskeyPRF.buildSlot(seed: seed, prfOutput: prfOutput, userId: account.userId, credentialId: credentialId,
                                                signingPrivateKey: keys.signingPrivateKey)
            try await slots.upload(slot, server: account.server)
            if isCurrent(account) { slotCredentialIds.insert(credentialId) }
            return .recoveryOn
        } catch {
            return .uploadFailed
        }
    }

    // MARK: username

    func updateAlias(_ alias: String) async throws {
        guard let account else { throw Failure.noAccount }
        let handle = try await service.updateAlias(alias, server: account.server)
        guard isCurrent(account) else { return }
        identity?.handle = handle
        if let identity { try? await account.database.setDocument(Key.identity, identity) }
    }

    /// Nil when it couldn't be checked. The user's own alias always counts as available.
    func isAliasAvailable(_ alias: String) async -> Bool? {
        if alias.lowercased() == self.alias?.lowercased() { return true }
        guard let account else { return nil }
        return try? await service.isAliasAvailable(alias, server: account.server)
    }

    // MARK: reminder

    /// "Saved for" is the signing key the words were confirmed for, so new keys read as unsaved again.
    @discardableResult
    func markRecoveryWordsSaved() -> Bool {
        guard !isStale, let keys else { return false }
        recoveryWordsSavedFor = keys.signingPublicKeyBase64
        persist(Key.savedFor, recoveryWordsSavedFor)
        return true
    }

    func snoozeReminder() {
        let date = now().addingTimeInterval(Self.reminderInterval)
        recoveryWordsRemindAfter = date
        persist(Key.remindAfter, Self.stored(date))
    }

    /// `app.security` as the account syncs it: absent until set on some device, so loading never writes over
    /// another device's.
    var securitySection: JSONValue? {
        var fields: [String: JSONValue] = [:]
        if let recoveryWordsSavedFor { fields[SecurityField.savedFor] = .string(recoveryWordsSavedFor) }
        if let recoveryWordsRemindAfter { fields[SecurityField.remindAfter] = .string(ISODate.format(recoveryWordsRemindAfter)) }
        return fields.isEmpty ? nil : .object(fields)
    }

    /// The account's `app.security`; a field that isn't a string clears the value, as the web's `adopt`.
    func adoptSecurity(_ section: JSONValue?) {
        recoveryWordsSavedFor = section?[SecurityField.savedFor]?.stringValue
        recoveryWordsRemindAfter = section?[SecurityField.remindAfter]?.stringValue.flatMap(ISODate.parse)
        guard securityLoaded else {
            adoptedSecurity = .some(section)
            return
        }
        adoptedSecurity = nil
        persist(Key.savedFor, recoveryWordsSavedFor)
        persist(Key.remindAfter, recoveryWordsRemindAfter.map(Self.stored))
    }

    /// Epoch milliseconds, as Android stores it.
    private static func stored(_ date: Date) -> String {
        String(Int64((date.timeIntervalSince1970 * 1000).rounded()))
    }

    private static func storedDate(_ text: String) -> Date? {
        Double(text).map { Date(timeIntervalSince1970: $0 / 1000) }
    }

    // MARK: personal blobs

    /// Nil without a seed, or when there's no blob yet. Throws `.unreadable` when this seed can't open it.
    func loadBlob(_ type: String) async throws -> JSONValue? {
        guard let account, let seed else { return nil }
        return try await blobs.load(type, seed: seed, userId: account.userId, server: account.server)
    }

    /// Refused while out of sync.
    func saveBlob(_ type: String, plaintext: String) async throws {
        guard let account else { throw Failure.noAccount }
        try await blobs.save(type, plaintext: plaintext, seed: writableSeed(), userId: account.userId, server: account.server)
    }

    func deleteBlob(_ type: String) async throws {
        guard let account else { throw Failure.noAccount }
        try await blobs.delete(type, server: account.server)
    }

    private func persist(_ key: String, _ value: String?) {
        guard let account else { return }
        Task { try? await account.database.setSetting(key, value) }
    }

    private func isCurrent(_ account: AccountSession) -> Bool {
        self.account === account
    }
}
