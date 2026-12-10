import Foundation
import ParchmentKit

enum ErrorMessage {
    /// What to tell the user about a failed request: the server's own message when it sent one.
    static func describe(_ error: Error) -> String {
        if let message = (error as? ApiError)?.message { return message }
        switch error.networkErrorKind {
        case .timeout: return String(localized: "messages.error.timeout.title")
        case .offline, .unreachable: return String(localized: "messages.error.network.title")
        case .client, .server, .cancelled, .unknown:
            return error is URLError ? String(localized: "messages.error.network.title") : String(localized: "messages.unknownError")
        }
    }
}
