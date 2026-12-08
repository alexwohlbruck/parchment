import Foundation

/// How an area's packs and packages add up to its progress and status (21b *Progress*, *Statuses*).
nonisolated enum OfflineProgress {
    /// A pack the engine reports errors for counts as failed once it saves nothing for this long while online.
    static let failAfter: TimeInterval = 120

    struct Pack: Equatable {
        var part: OfflinePart
        var completed: Int
        var expected: Int
        /// The engine's count is final rather than a running lower bound.
        var precise: Bool
        var bytes: Int
        var complete: Bool
        var failed = false
    }

    enum Package: Equatable {
        case pending
        case saved(bytes: Int)
        case failed
    }

    struct Summary: Equatable {
        var saved: Int
        var failed: Int
        var bytes: Int
        var percent: Int
        var complete: Bool
        /// Every part has stopped and at least one failed.
        var hasFailed: Bool
    }

    /// `planned` is the plan's count per part, the baseline until the engine knows its own.
    static func summarize(packs: [Pack], planned: [OfflinePart: Int], packages: [Package]) -> Summary {
        var saved = 0, failed = 0, bytes = 0, expected = 0
        for pack in packs {
            saved += pack.completed
            bytes += pack.bytes
            expected += pack.precise ? pack.expected : max(pack.expected, planned[pack.part] ?? 0)
        }
        for package in packages {
            expected += 1
            switch package {
            case .saved(let size):
                saved += 1
                bytes += size
            case .failed: failed += 1
            case .pending: break
            }
        }
        let complete = packs.allSatisfy(\.complete) && packages.allSatisfy { if case .saved = $0 { true } else { false } }
        let failedParts = packs.filter(\.failed).count + packages.filter { $0 == .failed }.count
        let stopped = packs.allSatisfy { $0.complete || $0.failed } && !packages.contains(.pending)
        let raw = expected > 0 ? Int(floor(100 * Double(saved + failed) / Double(expected))) : 0
        return Summary(saved: saved, failed: failedParts, bytes: bytes, percent: complete ? 100 : min(raw, 99),
                       complete: complete, hasFailed: stopped && failedParts > 0)
    }

    /// The failed rule: an error the engine reported, then no progress for `failAfter` while online.
    static func isFailed(lastError: Date?, lastProgress: Date, now: Date, online: Bool) -> Bool {
        guard online, let lastError, lastError > lastProgress else { return false }
        return now.timeIntervalSince(lastProgress) >= failAfter
    }

    static func status(_ summary: Summary, paused: Bool) -> OfflineRegionStatus {
        if summary.complete { return .ready }
        if paused { return .paused }
        return summary.hasFailed ? .failed : .downloading
    }
}
