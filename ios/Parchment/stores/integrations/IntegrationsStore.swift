import Foundation
import Observation

/// The configured integrations as `integrations.store.ts` reads them for location history: which capabilities are
/// active, the Dawarich credentials opened in memory, and the integrations marked as needing attention.
@Observable
final class IntegrationsStore: AccountScoped {
    static let shared = IntegrationsStore()

    private enum Key {
        static let configurations = "integrations:configurations"
        static let degraded = "integrations:degraded"
    }

    private(set) var records: [ConfiguredIntegration] = []
    private(set) var degraded: Set<String> = []
    /// The list is an answer, from the server or the last one cached, rather than nothing loaded yet.
    private(set) var isSettled = false

    @ObservationIgnored private var account: AccountSession?
    @ObservationIgnored private var opened: (envelope: String, seed: Data, credentials: DawarichCredentials?)?
    @ObservationIgnored private let identity: IdentityStore

    init(identity: IdentityStore = .shared) {
        self.identity = identity
    }

    var isLocationHistoryActive: Bool {
        dawarichRecord?.isActive(DawarichConfig.capability) ?? false
    }

    /// Route and Travel time need a routing engine (`isRoutingActive`).
    var isRoutingActive: Bool {
        records.contains { $0.isActive("routing") }
    }

    /// Some integration takes feedback (`isFeedbackActive`).
    var isFeedbackActive: Bool {
        records.contains { $0.isActive("feedback") }
    }

    /// The connected OpenStreetMap account's name; nil while none is connected (`osmProfile`).
    var osmDisplayName: String? {
        guard let record = records.first(where: { $0.integrationId == OsmConnectService.integrationId }) else { return nil }
        return record.config?["osmDisplayName"]?.stringValue ?? ""
    }

    private var dawarichRecord: ConfiguredIntegration? {
        records.first { $0.integrationId == DawarichConfig.integrationId }
    }

    /// Opened on each ask from the ciphertext, and kept only in memory; nil while the identity isn't ready.
    func dawarichCredentials() -> DawarichCredentials? {
        guard let envelope = dawarichRecord?.encryptedConfig, let seed = identity.readableSeed,
              let userId = account?.userId
        else { return nil }
        if let opened, opened.envelope == envelope, opened.seed == seed { return opened.credentials }
        let credentials = DawarichConfig.open(envelope, seed: seed, userId: userId)
        opened = (envelope, seed, credentials)
        return credentials
    }

    /// The configured list as the server last sent it; only the user's sealed configs reach the disk.
    func update(_ records: [ConfiguredIntegration]) {
        isSettled = true
        guard records != self.records else { return }
        self.records = records
        opened = nil
        guard let account else { return }
        Task { try? await account.database.setDocument(Key.configurations, records) }
    }

    /// The server couldn't be asked; what's held is all there will be until it can.
    func settle() {
        isSettled = true
    }

    func markDegraded(_ integrationId: String) {
        guard !degraded.contains(integrationId) else { return }
        degraded.insert(integrationId)
        persistDegraded()
    }

    func clearDegraded(_ integrationId: String) {
        guard degraded.remove(integrationId) != nil else { return }
        persistDegraded()
    }

    func isDegraded(_ integrationId: String) -> Bool { degraded.contains(integrationId) }

    func open(_ account: AccountSession) async {
        self.account = account
        if records.isEmpty, let cached = try? await account.database.document(Key.configurations, as: [ConfiguredIntegration].self) {
            records = cached
            isSettled = true
        }
        degraded = Set((try? await account.database.document(Key.degraded, as: [String].self)) ?? [])
        #if DEBUG
        if LaunchOptions.adminFixture { degraded.formUnion(AdminFixture.degraded) }
        #endif
    }

    func close() {
        account = nil
        records = []
        isSettled = false
        degraded = []
        opened = nil
    }

    private func persistDegraded() {
        guard let account else { return }
        Task { [ids = degraded.sorted()] in try? await account.database.setDocument(Key.degraded, ids) }
    }
}
