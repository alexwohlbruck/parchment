import Foundation
import ParchmentKit

/// The watch waiting on a sign-in code (`GET /auth/device-codes/:userCode`).
nonisolated struct DeviceCodeRequest: Decodable, Equatable, Sendable {
    enum Platform: String, Decodable, Sendable {
        case watchos
        case wearos

        var nameKey: String {
            switch self {
            case .watchos: "watch.sessions.appleWatch"
            case .wearos: "watch.sessions.wearOs"
            }
        }

        var systemImage: String {
            switch self {
            case .watchos: "applewatch"
            case .wearos: "watch.analog"
            }
        }
    }

    let platform: Platform
    let model: String
}

/// `device-code.service.ts`: a signed-in phone approving or declining a watch's sign-in code.
struct DeviceCodeService {
    var api: ApiClient = .shared

    func describe(_ userCode: String) async throws -> DeviceCodeRequest {
        try await api.get(Self.path(userCode))
    }

    func approve(_ userCode: String) async throws {
        try await api.post("\(Self.path(userCode))/approve")
    }

    func deny(_ userCode: String) async throws {
        try await api.post("\(Self.path(userCode))/deny")
    }

    private static func path(_ userCode: String) -> String {
        "auth/device-codes/\(userCode)"
    }
}
