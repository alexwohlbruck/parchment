import Foundation

enum ApiError: Error, Equatable {
    case status(Int, message: String?)
    case emptyResponse

    var statusCode: Int? {
        if case .status(let code, _) = self { code } else { nil }
    }

    /// The server's own explanation, when it sent one.
    var message: String? {
        if case .status(_, let message) = self { message } else { nil }
    }
}

/// The one HTTP client for our server. `ServerStore` points it at the selected server.
final class ApiClient {
    static let shared = ApiClient()

    static let sessionCookie = "auth_session"

    var baseURL = AppInfo.defaultServer.url

    /// Called with the server that answered 401.
    var onUnauthorized: ((URL) -> Void)?

    private let session: URLSession
    private let decoder = JSONDecoder()
    private let encoder = JSONEncoder()
    private var sessionTokens: [URL: String] = [:]
    private var cookies: [URL: [HTTPCookie]] = [:]

    init(configuration: URLSessionConfiguration = .default, timeout: TimeInterval = 15) {
        configuration.timeoutIntervalForRequest = timeout
        configuration.waitsForConnectivity = false
        // Cookies are handled per server below, so the session cookie can be left out.
        configuration.httpShouldSetCookies = false
        configuration.httpCookieAcceptPolicy = .never
        configuration.httpCookieStorage = nil
        session = URLSession(configuration: configuration)
    }

    /// Sessions are keyed by server, so a token is only ever sent to the server that issued it.
    func setSessionToken(_ token: String?, for server: URL) {
        sessionTokens[server] = token
        if token == nil { cookies[server] = nil }
    }

    func sessionToken(for server: URL) -> String? {
        sessionTokens[server]
    }

    func get<Response: Decodable>(_ path: String, query: [String: String] = [:], server: URL? = nil,
                                  timeout: TimeInterval? = nil) async throws -> Response {
        try decode(await send("GET", path, query: query, server: server, timeout: timeout))
    }

    /// The raw body, for a caller that needs more than `Decodable` keeps, such as key order.
    func getData(_ path: String, query: [String: String] = [:]) async throws -> Data {
        guard let data = try await send("GET", path, query: query) else { throw ApiError.emptyResponse }
        return data
    }

    /// For endpoints that answer 204 when there is nothing to return.
    func getIfPresent<Response: Decodable>(_ path: String) async throws -> Response? {
        guard let data = try await send("GET", path) else { return nil }
        return try decoder.decode(Response.self, from: data)
    }

    func post<Response: Decodable>(_ path: String, body: some Encodable) async throws -> Response {
        try decode(await send("POST", path, body: try encoder.encode(body)))
    }

    func post<Response: Decodable>(_ path: String) async throws -> Response {
        try decode(await send("POST", path))
    }

    func post(_ path: String, body: some Encodable) async throws {
        _ = try await send("POST", path, body: try encoder.encode(body))
    }

    func delete(_ path: String) async throws {
        _ = try await send("DELETE", path)
    }

    func delete(_ path: String, body: some Encodable) async throws {
        _ = try await send("DELETE", path, body: try encoder.encode(body))
    }

    func patch(_ path: String, body: some Encodable) async throws {
        _ = try await send("PATCH", path, body: try encoder.encode(body))
    }

    func put<Response: Decodable>(_ path: String, body: some Encodable) async throws -> Response {
        try decode(await send("PUT", path, body: try encoder.encode(body)))
    }

    /// One file as `multipart/form-data`.
    func upload<Response: Decodable>(_ path: String, file: Data, field: String, filename: String, mimeType: String) async throws -> Response {
        let boundary = "parchment-\(UUID().uuidString)"
        var body = Data()
        body.append(Data("--\(boundary)\r\n".utf8))
        body.append(Data("Content-Disposition: form-data; name=\"\(field)\"; filename=\"\(filename)\"\r\n".utf8))
        body.append(Data("Content-Type: \(mimeType)\r\n\r\n".utf8))
        body.append(file)
        body.append(Data("\r\n--\(boundary)--\r\n".utf8))
        return try decode(await send("POST", path, body: body, contentType: "multipart/form-data; boundary=\(boundary)"))
    }

    private func decode<Response: Decodable>(_ data: Data?) throws -> Response {
        guard let data else { throw ApiError.emptyResponse }
        return try decoder.decode(Response.self, from: data)
    }

    /// Returns nil for an empty body.
    private func send(
        _ method: String,
        _ path: String,
        query: [String: String] = [:],
        body: Data? = nil,
        contentType: String = "application/json",
        server: URL? = nil,
        timeout: TimeInterval? = nil
    ) async throws -> Data? {
        let server = server ?? baseURL
        var url = server.appending(path: path)
        if !query.isEmpty {
            url.append(queryItems: query.keys.sorted().map { URLQueryItem(name: $0, value: query[$0]) })
        }
        var request = URLRequest(url: url)
        request.httpMethod = method
        request.setValue(Locale.preferredLanguages.first, forHTTPHeaderField: "Accept-Language")
        request.setValue("application/json", forHTTPHeaderField: "Accept")
        request.setValue(AppInfo.userAgent, forHTTPHeaderField: "User-Agent")
        if let body {
            request.httpBody = body
            request.setValue(contentType, forHTTPHeaderField: "Content-Type")
        }
        if let token = sessionTokens[server] {
            request.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        }
        for (field, value) in HTTPCookie.requestHeaderFields(with: cookies[server] ?? []) {
            request.setValue(value, forHTTPHeaderField: field)
        }
        if let timeout { request.timeoutInterval = timeout }

        let (data, response) = try await session.data(for: request)
        guard let http = response as? HTTPURLResponse else { return data }
        storeCookies(from: http, url: url, server: server)

        guard (200..<300).contains(http.statusCode) else {
            if http.statusCode == 401 { onUnauthorized?(server) }
            let message = try? decoder.decode(ErrorBody.self, from: data).message
            throw ApiError.status(http.statusCode, message: message)
        }
        return data.isEmpty ? nil : data
    }

    /// Keeps short-lived cookies such as the WebAuthn challenge. The session itself travels as a bearer token.
    private func storeCookies(from response: HTTPURLResponse, url: URL, server: URL) {
        let fields = response.allHeaderFields.reduce(into: [String: String]()) { fields, header in
            if let name = header.key as? String, let value = header.value as? String { fields[name] = value }
        }
        let received = HTTPCookie.cookies(withResponseHeaderFields: fields, for: url)
            .filter { $0.name != Self.sessionCookie }
        guard !received.isEmpty else { return }
        var jar = (cookies[server] ?? []).filter { old in !received.contains { $0.name == old.name } }
        jar += received.filter { ($0.expiresDate ?? .distantFuture) > .now }
        cookies[server] = jar
    }
}

private struct ErrorBody: Decodable {
    let message: String
}
