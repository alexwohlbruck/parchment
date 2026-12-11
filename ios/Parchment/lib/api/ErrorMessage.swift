import Foundation
import ParchmentKit

enum ErrorMessage {
    /// What to tell the user about a failed request: the server's own message when it sent one.
    static func describe(_ error: Error) -> String {
        if let message = (error as? ApiError)?.message { return message }
        switch error.networkErrorKind {
        case .timeout: return timeout
        case .offline, .unreachable: return network
        case .client, .server, .cancelled, .unknown:
            return error is URLError ? network : String(localized: "messages.unknownError")
        }
    }

    /// The title, with the web's description under it (`getErrorMessage`).
    static var timeout: String {
        String(localized: "messages.error.timeout.title") + "\n" + String(localized: "messages.error.timeout.description")
    }

    static var network: String {
        String(localized: "messages.error.network.title") + "\n" + t("messages.error.network.description", ["appName": AppInfo.nameShort])
    }
}
