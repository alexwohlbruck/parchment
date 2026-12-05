import Foundation

enum ErrorMessage {
    /// What to tell the user about a failed request: the server's own message when it sent one.
    static func describe(_ error: Error) -> String {
        if let message = (error as? ApiError)?.message { return message }
        switch (error as? URLError)?.code {
        case .timedOut?: return String(localized: "messages.error.timeout.title")
        case .some: return String(localized: "messages.error.network.title")
        case nil: return String(localized: "messages.unknownError")
        }
    }
}
