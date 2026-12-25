import Foundation
import Observation
import ParchmentKit

/// `blocks.store.ts`: the authors this account has blocked and what it reported, so that content hides at once
/// without a refetch.
@Observable
final class BlocksStore: AccountScoped {
    static let shared = BlocksStore()

    private(set) var blocks: [UserBlock] = []
    private(set) var reported: Set<String> = []
    private(set) var hasLoaded = false

    @ObservationIgnored private let service: ModerationService

    init(service: ModerationService = ModerationService()) {
        self.service = service
    }

    var blockedKeys: Set<String> { Set(blocks.map(\.authorKey)) }

    func isBlocked(_ authorKey: String?) -> Bool {
        authorKey.map(blockedKeys.contains) ?? false
    }

    func isHidden(_ target: ReportTarget) -> Bool {
        isBlocked(target.authorKey) || reported.contains(target.contentKey)
    }

    func open(_ account: AccountSession) async {}

    func close() {
        blocks = []
        reported = []
        hasLoaded = false
    }

    func refresh() async {
        guard let list = try? await service.blocks() else { return }
        blocks = list.blocks
        reported.formUnion(list.reported)
        hasLoaded = true
    }

    func ensureLoaded() async {
        if !hasLoaded { await refresh() }
    }

    func block(authorKey: String, label: String) async throws {
        let created = try await service.block(authorKey: authorKey, label: label)
        blocks = [created] + blocks.filter { $0.authorKey != authorKey }
    }

    func report(_ target: ReportTarget, reason: ReportReason, details: String) async throws {
        try await service.report(target, reason: reason, details: details)
        reported.insert(target.contentKey)
    }

    func unblock(_ block: UserBlock) async throws {
        try await service.unblock(id: block.id)
        blocks.removeAll { $0.id == block.id }
    }
}
