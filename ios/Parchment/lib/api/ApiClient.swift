import Foundation

enum ApiError: Error {
    case status(Int)
}

/// The one HTTP client for our server. `ServerStore` points it at the selected server.
final class ApiClient {
    static let shared = ApiClient()

    var baseURL = AppInfo.defaultServer.url

    private let session: URLSession
    private let decoder = JSONDecoder()

    init(timeout: TimeInterval = 15) {
        let configuration = URLSessionConfiguration.default
        configuration.timeoutIntervalForRequest = timeout
        configuration.waitsForConnectivity = false
        session = URLSession(configuration: configuration)
    }

    func get<Response: Decodable>(_ path: String, timeout: TimeInterval? = nil) async throws -> Response {
        var request = URLRequest(url: baseURL.appending(path: path))
        request.setValue(Locale.preferredLanguages.first, forHTTPHeaderField: "Accept-Language")
        request.setValue("application/json", forHTTPHeaderField: "Accept")
        if let timeout { request.timeoutInterval = timeout }

        let (data, response) = try await session.data(for: request)
        if let http = response as? HTTPURLResponse, !(200..<300).contains(http.statusCode) {
            throw ApiError.status(http.statusCode)
        }
        return try decoder.decode(Response.self, from: data)
    }
}
