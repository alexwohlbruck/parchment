import Foundation
import ParchmentKit

enum HealthService {
    /// The server's unauthenticated liveness check, `GET /`.
    static func liveness(of server: URL) async throws -> Liveness {
        try await ApiClient.shared.get("/", server: server, timeout: 5)
    }
}
