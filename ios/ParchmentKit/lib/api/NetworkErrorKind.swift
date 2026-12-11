import Foundation

/// Port of `lib/network-errors.ts`: why a request failed, so callers can fall back, queue or stay quiet
/// without reading `URLError` codes.
public nonisolated enum NetworkErrorKind: String, Sendable {
    case offline, unreachable, timeout, client, server, cancelled, unknown

    /// The network or the server is the problem; try again later (`isRetriableNetworkError`).
    public var isRetriable: Bool {
        self == .offline || self == .unreachable || self == .timeout
    }

    /// Never worth showing to the user (`isQuietNetworkError`).
    public var isQuiet: Bool {
        self == .offline || self == .cancelled
    }

    /// `pathSatisfied` is whether the device had a usable network path when the request failed.
    public static func classify(_ error: Error, pathSatisfied: Bool) -> NetworkErrorKind {
        if let api = error as? ApiError { return api.kind }
        if error is CancellationError { return .cancelled }
        guard let code = (error as? URLError)?.code else { return .unknown }
        return classify(code, pathSatisfied: pathSatisfied)
    }

    public static func classify(_ code: URLError.Code, pathSatisfied: Bool) -> NetworkErrorKind {
        switch code {
        case .notConnectedToInternet, .networkConnectionLost, .dataNotAllowed:
            pathSatisfied ? .unreachable : .offline
        case .cannotConnectToHost, .cannotFindHost, .dnsLookupFailed: .unreachable
        case .timedOut: .timeout
        case .cancelled: .cancelled
        default: .unknown
        }
    }

    public static func ofStatus(_ status: Int) -> NetworkErrorKind {
        switch status {
        case 500...: .server
        case 400..<500: .client
        default: .unknown
        }
    }
}

extension Error {
    /// The kind `ApiClient` stamped on the failure, or a classification made now.
    public nonisolated var networkErrorKind: NetworkErrorKind {
        NetworkErrorKind.classify(self, pathSatisfied: true)
    }
}
