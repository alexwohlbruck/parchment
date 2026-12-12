import Foundation

/// Which tile requests to start and cancel, given what the camera wants (31i *Tile loading* 3, 5, 6 and 8). Pure: the
/// caller does the I/O and reports back.
public nonisolated struct TileFetchQueue: Sendable {
    public static let concurrency = 4
    public static let retryDelay: TimeInterval = 2
    /// Requests outside the retained set are cancelled once the map has moved this many tiles.
    public static let pruneDistance = 2.0

    private struct Failure: Sendable {
        var attempts: Int
        var notBefore: Date?
    }

    public private(set) var inFlight: Set<TileID> = []
    private var failures: [TileID: Failure] = [:]

    public init() {}

    /// Requests to start now: wanted, not already loaded or loading, not waiting out a failure, within the limit.
    public mutating func start(wanted: [TileID], isLoaded: (TileID) -> Bool, now: Date) -> [TileID] {
        var started: [TileID] = []
        for tile in wanted where inFlight.count < Self.concurrency {
            guard !inFlight.contains(tile), !isLoaded(tile), canTry(tile, now: now) else { continue }
            inFlight.insert(tile)
            started.append(tile)
        }
        return started
    }

    /// Requests to cancel: those in flight that the camera no longer keeps.
    public mutating func prune(keeping retained: Set<TileID>) -> [TileID] {
        let dropped = inFlight.subtracting(retained)
        inFlight.subtract(dropped)
        return Array(dropped)
    }

    public mutating func succeeded(_ tile: TileID) {
        inFlight.remove(tile)
        failures[tile] = nil
    }

    public mutating func cancelled(_ tile: TileID) {
        inFlight.remove(tile)
    }

    /// The first failure retries after `retryDelay` (or the server's `Retry-After`); after that it waits for `mapMoved`.
    public mutating func failed(_ tile: TileID, now: Date, retryAfter: TimeInterval? = nil) {
        inFlight.remove(tile)
        let attempts = (failures[tile]?.attempts ?? 0) + 1
        let wait = retryAfter ?? (attempts == 1 ? Self.retryDelay : nil)
        failures[tile] = Failure(attempts: attempts, notBefore: wait.map { now.addingTimeInterval($0) })
    }

    /// The map moved: tiles that gave up may try again, still honouring any `Retry-After`.
    public mutating func mapMoved(now: Date) {
        failures = failures.filter { $0.value.notBefore.map { $0 > now } ?? false }
    }

    /// When the next waiting retry falls due, for the caller to wake up then.
    public func nextRetry(after now: Date) -> Date? {
        failures.values.compactMap(\.notBefore).filter { $0 > now }.min()
    }

    private func canTry(_ tile: TileID, now: Date) -> Bool {
        guard let failure = failures[tile] else { return true }
        guard let notBefore = failure.notBefore else { return false }
        return now >= notBefore
    }
}
