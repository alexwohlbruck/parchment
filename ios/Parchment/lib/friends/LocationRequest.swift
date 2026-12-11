import Foundation
import ParchmentKit

/// `POST /location/e2ee/request`'s answer.
nonisolated struct RequestAnswer: Codable, Equatable, Sendable {
    enum Status: String, Codable, Sendable { case fresh, requested, pending, throttled, unavailable }
    enum Reason: String, Codable, Sendable { case open, live }

    var status: Status
    var requestId: String?
    var requestedAt: String
    var expiresAt: String
    var retryAfter: Double?

    var requestedDate: Date? { ISODate.parse(requestedAt) }
    var expiresDate: Date? { ISODate.parse(expiresAt) }

    static func throttled(now: Date = .now) -> RequestAnswer {
        RequestAnswer(status: .throttled, requestedAt: ISODate.format(now), expiresAt: ISODate.format(now))
    }
}

/// `lib/friends/location-request.ts`: when a viewer asks for a fix and how long "Updating…" shows.
nonisolated enum LocationRequest {
    static let freshFor: TimeInterval = 60
    static let timeout: TimeInterval = 20
    static let liveInterval: TimeInterval = 45
    static let liveMax: TimeInterval = 5 * 60

    /// Opening a friend asks for a fix unless the one shown is under a minute old.
    static func shouldRequest(lastFixAt: Date?, now: Date) -> Bool {
        guard let lastFixAt else { return true }
        return now.timeIntervalSince(lastFixAt) >= freshFor
    }

    /// Only an answer that waits on a device means "Updating…".
    static func isWaiting(_ status: RequestAnswer.Status) -> Bool {
        status == .requested || status == .pending
    }

    /// From a waiting answer until a fix newer than the request lands or the request expires.
    static func isUpdating(_ pending: RequestAnswer?, lastFixAt: Date?, now: Date) -> Bool {
        guard let pending, let expires = pending.expiresDate, now < expires else { return false }
        guard let lastFixAt, let requested = pending.requestedDate else { return true }
        return lastFixAt < requested
    }

    /// Live mode runs until 5 min pass without an interaction.
    static func isLiveActive(lastInteraction: Date, now: Date) -> Bool {
        now.timeIntervalSince(lastInteraction) < liveMax
    }

    /// 20h-d: a friend who lets others check only on request is drawn only while their page is open.
    static func isOnMap(handle: String, onRequest: Bool, revealed: String?) -> Bool {
        !onRequest || revealed.map { Handle.canonical($0) == Handle.canonical(handle) } == true
    }
}
