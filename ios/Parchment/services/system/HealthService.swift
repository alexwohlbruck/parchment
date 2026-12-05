enum HealthService {
    /// The server's unauthenticated liveness check, `GET /`.
    static func liveness() async throws -> Liveness {
        try await ApiClient.shared.get("/", timeout: 5)
    }
}
