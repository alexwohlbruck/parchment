import Foundation

/// Who the watch is, sent with its first message so the phone can make it a session.
public nonisolated struct WatchHello: Codable, Equatable, Sendable {
    public var deviceId: String
    public var model: String
    public var appVersion: String
    /// The watch's link key (31m), base64; absent when it can't keep secrets, so the phone sends it no keys.
    public var keysPublicKey: String?

    public init(deviceId: String, model: String, appVersion: String, keysPublicKey: String? = nil) {
        self.deviceId = deviceId
        self.model = model
        self.appVersion = appVersion
        self.keysPublicKey = keysPublicKey
    }
}

/// The watch's own session, made by the phone (`POST /auth/sessions/companion`) or by a device code.
public nonisolated struct WatchSession: Codable, Equatable, Sendable {
    public var server: URL
    public var token: String
    public var sessionId: String
    public var expiresAt: Date?
    /// Shown while signing in, as *Signing in as {handle}*.
    public var handle: String?
    public var deviceId: String

    public init(server: URL, token: String, sessionId: String, expiresAt: Date? = nil, handle: String? = nil, deviceId: String) {
        self.server = server
        self.token = token
        self.sessionId = sessionId
        self.expiresAt = expiresAt
        self.handle = handle
        self.deviceId = deviceId
    }
}

/// A watch destination: a saved place, a recent or a search result.
public nonisolated struct WatchDestination: Codable, Equatable, Hashable, Sendable {
    public var name: String
    public var coordinates: Coordinates

    public init(name: String, coordinates: Coordinates) {
        self.name = name
        self.coordinates = coordinates
    }
}

/// What the watch asks of the phone. Each gets a `WatchReply`.
public nonisolated enum WatchCommand: Codable, Equatable, Sendable {
    case requestSession(WatchHello)
    case startGuidance(destination: WatchDestination, mode: String)
    case endGuidance
    case setMuted(Bool)
    case watchActive(Bool)
    case refreshContext
    /// A search or place opened on the watch, for 13d's recents on the phone.
    case addRecent(WatchContext.Recent)
    /// A place marked on the watch, for the phone's private *Marked locations* collection (31n).
    case addMarkedLocation(MarkedLocation)
    /// Share arrival (31o): the phone tells the chosen friends, through its own location sharing.
    case shareArrival(WatchArrival)
}

public nonisolated enum WatchReply: Codable, Equatable, Sendable {
    public enum Failure: String, Codable, Sendable { case needsPhone, signedOut, failed, refused }

    case ok
    case session(WatchSession)
    case error(Failure)
}

/// Everything that crosses between the phone and the watch, as one dictionary WatchConnectivity can carry: a kind and
/// a JSON payload, so neither side depends on property-list types.
public nonisolated enum WatchMessage: Equatable, Sendable {
    case hello(WatchHello)
    case session(WatchSession)
    case signOut
    case context(WatchContext)
    case guidance(WatchGuidanceState)
    case command(WatchCommand)
    case reply(WatchReply)
    /// The guidance route's steps still ahead, sent when they change rather than with every state.
    case steps([WatchRoute.Step])
    /// The guidance route's thinned line, sent once per route for the map page.
    case routeLine([Coordinates])
    /// 31k: the guided leg with its geometry, at the start and on every reroute, so the watch can take over alone.
    case route(WatchGuideRoute)
    /// 31k: guidance moving to the receiver, answered with a reply.
    case handoff(WatchHandoff)
    /// 31k: who guides now, answered with a reply.
    case ownership(WatchOwnership)
    /// 31m: the read keys, sealed to the watch's link key.
    case keys(WatchKeyEnvelope)
    /// 31m: *Friends and private places on your watch* was turned off.
    case keysRevoked

    static let kindKey = "kind"
    static let payloadKey = "payload"

    private enum Kind: String { case hello, session, signOut, context, guidance, command, reply, steps, routeLine, route, handoff, ownership, keys, keysRevoked }

    private static let encoder: JSONEncoder = {
        let encoder = JSONEncoder()
        encoder.dateEncodingStrategy = .millisecondsSince1970
        return encoder
    }()

    private static let decoder: JSONDecoder = {
        let decoder = JSONDecoder()
        decoder.dateDecodingStrategy = .millisecondsSince1970
        return decoder
    }()

    public func encoded() throws -> [String: Any] {
        let (kind, payload): (Kind, Data?) = switch self {
        case .hello(let hello): (.hello, try Self.encoder.encode(hello))
        case .session(let session): (.session, try Self.encoder.encode(session))
        case .signOut: (.signOut, nil)
        case .context(let context): (.context, try Self.encoder.encode(context))
        case .guidance(let state): (.guidance, try Self.encoder.encode(state))
        case .command(let command): (.command, try Self.encoder.encode(command))
        case .reply(let reply): (.reply, try Self.encoder.encode(reply))
        case .steps(let steps): (.steps, try Self.encoder.encode(steps))
        case .routeLine(let line): (.routeLine, try Self.encoder.encode(line))
        case .route(let route): (.route, try Self.encoder.encode(route))
        case .handoff(let handoff): (.handoff, try Self.encoder.encode(handoff))
        case .ownership(let ownership): (.ownership, try Self.encoder.encode(ownership))
        case .keys(let envelope): (.keys, try Self.encoder.encode(envelope))
        case .keysRevoked: (.keysRevoked, nil)
        }
        var message: [String: Any] = [Self.kindKey: kind.rawValue]
        if let payload { message[Self.payloadKey] = payload }
        return message
    }

    /// Nil for a kind or payload this build doesn't know, such as one from a newer phone.
    public init?(_ message: [String: Any]) {
        guard let raw = message[Self.kindKey] as? String, let kind = Kind(rawValue: raw) else { return nil }
        let payload = message[Self.payloadKey] as? Data
        func decode<T: Decodable>(_ type: T.Type) -> T? { payload.flatMap { try? Self.decoder.decode(type, from: $0) } }
        switch kind {
        case .hello: guard let value = decode(WatchHello.self) else { return nil }; self = .hello(value)
        case .session: guard let value = decode(WatchSession.self) else { return nil }; self = .session(value)
        case .signOut: self = .signOut
        case .context: guard let value = decode(WatchContext.self) else { return nil }; self = .context(value)
        case .guidance: guard let value = decode(WatchGuidanceState.self) else { return nil }; self = .guidance(value)
        case .command: guard let value = decode(WatchCommand.self) else { return nil }; self = .command(value)
        case .reply: guard let value = decode(WatchReply.self) else { return nil }; self = .reply(value)
        case .steps: guard let value = decode([WatchRoute.Step].self) else { return nil }; self = .steps(value)
        case .routeLine: guard let value = decode([Coordinates].self) else { return nil }; self = .routeLine(value)
        case .route: guard let value = decode(WatchGuideRoute.self) else { return nil }; self = .route(value)
        case .handoff: guard let value = decode(WatchHandoff.self) else { return nil }; self = .handoff(value)
        case .ownership: guard let value = decode(WatchOwnership.self) else { return nil }; self = .ownership(value)
        case .keys: guard let value = decode(WatchKeyEnvelope.self) else { return nil }; self = .keys(value)
        case .keysRevoked: self = .keysRevoked
        }
    }

    /// The context's version, read before decoding the rest, so a newer phone's context asks for an update rather than
    /// failing quietly.
    public static func contextVersion(_ message: [String: Any]) -> Int? {
        guard message[kindKey] as? String == Kind.context.rawValue, let payload = message[payloadKey] as? Data else { return nil }
        struct Versioned: Decodable { var version: Int }
        return try? decoder.decode(Versioned.self, from: payload).version
    }

    /// The JSON payload's size in bytes, for the context's 48 KB budget.
    public static func payloadSize(_ context: WatchContext) -> Int {
        (try? encoder.encode(context).count) ?? 0
    }
}
