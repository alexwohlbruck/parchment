import Foundation

/// `POST /auth/device-codes`: the code the watch shows while a signed-in browser or phone approves it.
public nonisolated struct DeviceCodeGrant: Codable, Equatable, Sendable {
    public var deviceCode: String
    public var userCode: String
    public var verificationUri: String
    public var interval: Int
    public var expiresIn: Int

    public init(deviceCode: String, userCode: String, verificationUri: String, interval: Int, expiresIn: Int) {
        self.deviceCode = deviceCode
        self.userCode = userCode
        self.verificationUri = verificationUri
        self.interval = interval
        self.expiresIn = expiresIn
    }

    /// "ABC DEF": two groups of three, easier to read off a wrist.
    public var grouped: String {
        userCode.count == 6 ? "\(userCode.prefix(3)) \(userCode.suffix(3))" : userCode
    }
}

/// A session from a device code or the phone (`{ token, expiresAt, sessionId }`).
public nonisolated struct IssuedSession: Codable, Equatable, Sendable {
    public var token: String
    public var expiresAt: String?
    public var sessionId: String

    public init(token: String, expiresAt: String? = nil, sessionId: String) {
        self.token = token
        self.expiresAt = expiresAt
        self.sessionId = sessionId
    }
}

/// RFC 8628's polling, as `POST /auth/device-codes/token` answers it.
public nonisolated enum DeviceCodePolling {
    public enum Step: Equatable, Sendable {
        /// Ask again after this many seconds.
        case wait(Int)
        case approved
        case expired
        case denied
        case failed
    }

    /// RFC 8628 §3.5: each `slow_down` adds 5 s to the interval for the rest of the flow.
    public static let slowDownStep = 5

    /// The next step for a poll's status, and the interval from then on.
    public static func next(status: Int, interval: Int) -> (step: Step, interval: Int) {
        switch status {
        case 200..<300: (.approved, interval)
        case 428: (.wait(interval), interval)
        case 429: (.wait(interval + slowDownStep), interval + slowDownStep)
        case 410: (.expired, interval)
        case 403: (.denied, interval)
        default: (.failed, interval)
        }
    }
}
