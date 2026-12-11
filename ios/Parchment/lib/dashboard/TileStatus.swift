import Foundation

/// What a dashboard tile reports about ongoing work, beside its title (`lib/dashboard/tile-status.ts`, 30).
nonisolated struct TileStatus: Equatable, Sendable {
    enum Indicator: Equatable, Sendable { case progress, spinner, live, dot, none }

    struct Text: Equatable, Sendable {
        var key: String
        /// Picks the plural form.
        var count: Int?
        var params: [String: Int] = [:]
    }

    var indicator: Indicator
    var text: Text
    var error = false
    /// 0–100, for `progress`.
    var percent: Int?
}

nonisolated enum TileStatuses {
    struct OfflineArea: Equatable {
        var status: OfflineRegionStatus
        var percent: Int
        /// Parts to save, weighting the area in the overall percent.
        var total: Int
        /// Parts that couldn't be saved.
        var failed: Int
    }

    private static func overallPercent(_ areas: [OfflineArea]) -> Int {
        let total = areas.reduce(0) { $0 + $1.total }
        guard total > 0 else { return areas.reduce(0) { $0 + $1.percent } / max(areas.count, 1) }
        return areas.reduce(0) { $0 + $1.percent * $1.total } / total
    }

    /// Saving beats paused beats failed; saved areas at rest show nothing.
    static func offlineMaps(_ areas: [OfflineArea]) -> TileStatus? {
        let saving = areas.filter { $0.status == .downloading }
        if !saving.isEmpty {
            let percent = overallPercent(saving)
            return TileStatus(indicator: .progress, text: .init(key: "offlineMaps.region.saving", params: ["percent": percent]), percent: percent)
        }
        let paused = areas.filter { $0.status == .paused }
        if !paused.isEmpty {
            return TileStatus(indicator: .none, text: .init(key: "offlineMaps.region.paused", params: ["percent": overallPercent(paused)]))
        }
        let failed = areas.filter { $0.status == .failed }.reduce(0) { $0 + $1.failed }
        if failed > 0 { return TileStatus(indicator: .none, text: .init(key: "dashboard.status.notSaved", count: failed), error: true) }
        return nil
    }

    /// How the last question ended while Ask wasn't open.
    enum AskUnseen: Equatable, Sendable { case done, error }

    static func ask(running: Bool, unseen: AskUnseen?) -> TileStatus? {
        if running { return TileStatus(indicator: .spinner, text: .init(key: "dashboard.status.thinking")) }
        switch unseen {
        case .done: return TileStatus(indicator: .dot, text: .init(key: "dashboard.status.answerReady"))
        case .error: return TileStatus(indicator: .none, text: .init(key: "dashboard.status.notAnswered"), error: true)
        case nil: return nil
        }
    }

    /// Invitations wait on the user, so they win over sharing, which only reports.
    static func lookout(invitations: Int, sharingWith: Int) -> TileStatus? {
        if invitations > 0 { return TileStatus(indicator: .dot, text: .init(key: "dashboard.status.invitations", count: invitations)) }
        if sharingWith > 0 {
            return TileStatus(indicator: .live, text: .init(key: "dashboard.status.sharing", count: sharingWith))
        }
        return nil
    }

    enum Recording: Equatable, Sendable { case off, recording, paused }

    static func timeline(_ recording: Recording) -> TileStatus? {
        switch recording {
        case .recording: TileStatus(indicator: .live, text: .init(key: "locationRecording.status.recording"))
        case .paused: TileStatus(indicator: .none, text: .init(key: "locationRecording.pausedIndefinitely"))
        case .off: nil
        }
    }

    /// The library tiles with offline writes, by the queue's mutation type prefix.
    enum LibraryTile: String, Sendable {
        case collections = "bookmark", routes = "route", canvases = "canvas"
    }

    struct QueuedChange: Equatable {
        var type: String
        var failed: Bool
    }

    static func library(_ queue: [QueuedChange], tile: LibraryTile) -> TileStatus? {
        let mine = queue.filter { $0.type.hasPrefix(tile.rawValue + ":") }
        if mine.contains(where: \.failed) { return TileStatus(indicator: .none, text: .init(key: "offline.sync.failed"), error: true) }
        guard !mine.isEmpty else { return nil }
        return TileStatus(indicator: .none, text: .init(key: "dashboard.status.pending", count: mine.count))
    }
}
