import Foundation

public nonisolated enum ApiError: Error, Equatable {
    case status(Int, message: String?)
    case emptyResponse
    /// No response came back, or a read was held back while offline. The code is the transport's, if any.
    case network(NetworkErrorKind, URLError.Code?)

    public static let offline = ApiError.network(.offline, nil)

    public var statusCode: Int? {
        if case .status(let code, _) = self { code } else { nil }
    }

    /// The server's own explanation, when it sent one.
    public var message: String? {
        if case .status(_, let message) = self { message } else { nil }
    }

    public var kind: NetworkErrorKind {
        switch self {
        case .status(let code, _): .ofStatus(code)
        case .emptyResponse: .unknown
        case .network(let kind, _): kind
        }
    }
}

/// What the connectivity layer learns from each request to the selected server, and whether reads may go out.
public protocol NetworkReachability: AnyObject {
    var isOffline: Bool { get }
    var pathSatisfied: Bool { get }
    func reportReachable()
    func reportUnreachable()
}

/// A response's status and body, for callers that tell 200 from 204.
public nonisolated struct ApiResponse: Sendable {
    public var status: Int
    public var data: Data?

    public init(status: Int, data: Data? = nil) {
        self.status = status
        self.data = data
    }
}

/// The one HTTP client for our server. `ServerStore` points it at the selected server.
public final class ApiClient {
    public static let shared = ApiClient()

    public static let sessionCookie = "auth_session"

    public var baseURL = AppInfo.defaultServer.url

    /// Called with the server that answered 401.
    public var onUnauthorized: ((URL) -> Void)?

    /// Set by the connectivity service. Without one, the client never treats itself as offline.
    public weak var reachability: NetworkReachability?

    private let session: URLSession
    private let decoder = JSONDecoder()
    private let encoder = JSONEncoder()
    private var sessionTokens: [URL: String] = [:]
    private var cookies: [URL: [HTTPCookie]] = [:]

    public init(configuration: URLSessionConfiguration = .default, timeout: TimeInterval = 15) {
        configuration.timeoutIntervalForRequest = timeout
        configuration.waitsForConnectivity = false
        // Cookies are handled per server below, so the session cookie can be left out.
        configuration.httpShouldSetCookies = false
        configuration.httpCookieAcceptPolicy = .never
        configuration.httpCookieStorage = nil
        session = URLSession(configuration: configuration)
    }

    /// Sessions are keyed by server, so a token is only ever sent to the server that issued it.
    public func setSessionToken(_ token: String?, for server: URL) {
        sessionTokens[server] = token
        if token == nil { cookies[server] = nil }
    }

    public func sessionToken(for server: URL) -> String? {
        sessionTokens[server]
    }

    public func get<Response: Decodable>(_ path: String, query: [String: String] = [:], headers: [String: String] = [:], server: URL? = nil,
                                  timeout: TimeInterval? = nil, allowOffline: Bool = false) async throws -> Response {
        try decode(await send("GET", path, query: query, headers: headers, server: server, timeout: timeout, allowOffline: allowOffline).data)
    }

    /// For the public endpoints: no session or cookies go out, and a 401 never ends a session.
    public func getAnonymous<Response: Decodable>(_ path: String, server: URL) async throws -> Response {
        try decode(await send("GET", path, server: server, anonymous: true).data)
    }

    /// The raw body, for a caller that needs more than `Decodable` keeps, such as key order.
    public func getData(_ path: String, query: [String: String] = [:]) async throws -> Data {
        guard let data = try await send("GET", path, query: query).data else { throw ApiError.emptyResponse }
        return data
    }

    /// For endpoints that answer 204 when there is nothing to return.
    public func getIfPresent<Response: Decodable>(_ path: String, server: URL? = nil) async throws -> Response? {
        guard let data = try await send("GET", path, server: server).data else { return nil }
        return try decoder.decode(Response.self, from: data)
    }

    public func post<Response: Decodable>(_ path: String, body: some Encodable, headers: [String: String] = [:], server: URL? = nil,
                                   timeout: TimeInterval? = nil) async throws -> Response {
        try decode(await send("POST", path, headers: headers, body: try encoder.encode(body), server: server, timeout: timeout).data)
    }

    /// The raw body of a POST, for a caller that decodes a large answer off the main thread.
    public func postData(_ path: String, body: some Encodable, timeout: TimeInterval? = nil) async throws -> Data {
        guard let data = try await send("POST", path, body: try encoder.encode(body), timeout: timeout).data else { throw ApiError.emptyResponse }
        return data
    }

    public func post<Response: Decodable>(_ path: String, server: URL? = nil) async throws -> Response {
        try decode(await send("POST", path, server: server).data)
    }

    @discardableResult
    public func post(_ path: String, body: some Encodable, server: URL? = nil) async throws -> ApiResponse {
        try await send("POST", path, body: try encoder.encode(body), server: server)
    }

    @discardableResult
    public func post(_ path: String, server: URL? = nil) async throws -> ApiResponse {
        try await send("POST", path, server: server)
    }

    public func put<Response: Decodable>(_ path: String, body: some Encodable, server: URL? = nil) async throws -> Response {
        try decode(await send("PUT", path, body: try encoder.encode(body), server: server).data)
    }

    @discardableResult
    public func put(_ path: String, body: some Encodable, server: URL? = nil) async throws -> ApiResponse {
        try await send("PUT", path, body: try encoder.encode(body), server: server)
    }

    public func patch<Response: Decodable>(_ path: String, body: some Encodable, server: URL? = nil) async throws -> Response {
        try decode(await send("PATCH", path, body: try encoder.encode(body), server: server).data)
    }

    @discardableResult
    public func patch(_ path: String, body: some Encodable, server: URL? = nil) async throws -> ApiResponse {
        try await send("PATCH", path, body: try encoder.encode(body), server: server)
    }

    @discardableResult
    public func delete(_ path: String, query: [String: String] = [:], server: URL? = nil) async throws -> ApiResponse {
        try await send("DELETE", path, query: query, server: server)
    }

    /// `DELETE /library/bookmarks/:id { collectionIds }` carries a body.
    @discardableResult
    public func delete(_ path: String, body: some Encodable, server: URL? = nil) async throws -> ApiResponse {
        try await send("DELETE", path, body: try encoder.encode(body), server: server)
    }

    /// One file as `multipart/form-data`.
    public func upload<Response: Decodable>(_ path: String, file: Data, field: String, filename: String, mimeType: String) async throws -> Response {
        try await upload(path, fields: [], files: [MultipartFile(field: field, filename: filename, mimeType: mimeType, data: file)])
    }

    /// Text fields and files as one `multipart/form-data` body.
    public func upload<Response: Decodable>(_ path: String, fields: [(String, String)], files: [MultipartFile]) async throws -> Response {
        let boundary = "parchment-\(UUID().uuidString)"
        let body = MultipartFile.body(boundary: boundary, fields: fields, files: files)
        return try decode(await send("POST", path, body: body, contentType: "multipart/form-data; boundary=\(boundary)").data)
    }

    private func decode<Response: Decodable>(_ data: Data?) throws -> Response {
        guard let data else { throw ApiError.emptyResponse }
        return try decoder.decode(Response.self, from: data)
    }

    /// Reads fail at once while offline, unless `allowOffline`; writes go out anyway, and the queue decides.
    private func send(
        _ method: String,
        _ path: String,
        query: [String: String] = [:],
        headers: [String: String] = [:],
        body: Data? = nil,
        contentType: String = "application/json",
        server: URL? = nil,
        timeout: TimeInterval? = nil,
        allowOffline: Bool = false,
        anonymous: Bool = false
    ) async throws -> ApiResponse {
        let server = server ?? baseURL
        if method == "GET", !allowOffline, reachability?.isOffline == true { throw ApiError.offline }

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
        if !anonymous, let token = sessionTokens[server] {
            request.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        }
        for (field, value) in HTTPCookie.requestHeaderFields(with: anonymous ? [] : cookies[server] ?? []) {
            request.setValue(value, forHTTPHeaderField: field)
        }
        for (field, value) in headers { request.setValue(value, forHTTPHeaderField: field) }
        if let timeout { request.timeoutInterval = timeout }

        let data: Data
        let response: URLResponse
        do {
            (data, response) = try await session.data(for: request)
        } catch {
            throw noResponse(error, server: server)
        }
        guard let http = response as? HTTPURLResponse else { return ApiResponse(status: 200, data: data) }
        if server == baseURL { reachability?.reportReachable() }
        if !anonymous { storeCookies(from: http, url: url, server: server) }

        guard (200..<300).contains(http.statusCode) else {
            if http.statusCode == 401, !anonymous { onUnauthorized?(server) }
            let message = try? decoder.decode(ErrorBody.self, from: data).message
            throw ApiError.status(http.statusCode, message: message)
        }
        return ApiResponse(status: http.statusCode, data: data.isEmpty ? nil : data)
    }

    /// Stamps the failure with its kind, and tells connectivity when the selected server didn't answer.
    private func noResponse(_ error: Error, server: URL) -> Error {
        let kind = NetworkErrorKind.classify(error, pathSatisfied: reachability?.pathSatisfied ?? true)
        if server == baseURL, kind == .unreachable || kind == .timeout { reachability?.reportUnreachable() }
        if kind == .cancelled, error is CancellationError { return error }
        return ApiError.network(kind, (error as? URLError)?.code)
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

extension ApiClient {
    /// A streamed `POST` (Ask's Server-Sent Events): the same base URL, session and language as `send`, on its own
    /// session with no total timeout and a 120 s idle read timeout. A non-2xx status reads the body and throws.
    public func stream(_ path: String, body: some Encodable) async throws -> URLSession.AsyncBytes {
        let server = baseURL
        var request = URLRequest(url: server.appending(path: path))
        request.httpMethod = "POST"
        request.httpBody = try encoder.encode(body)
        request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        request.setValue("text/event-stream", forHTTPHeaderField: "Accept")
        request.setValue(Locale.preferredLanguages.first, forHTTPHeaderField: "Accept-Language")
        request.setValue(AppInfo.userAgent, forHTTPHeaderField: "User-Agent")
        if let token = sessionTokens[server] { request.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization") }
        let bytes: URLSession.AsyncBytes, response: URLResponse
        do {
            (bytes, response) = try await Self.streamSession.bytes(for: request)
        } catch {
            throw noResponse(error, server: server)
        }
        guard let http = response as? HTTPURLResponse, !(200..<300).contains(http.statusCode) else { return bytes }
        var data = Data()
        for try await byte in bytes { data.append(byte) }
        if http.statusCode == 401 { onUnauthorized?(server) }
        throw StreamError(status: http.statusCode, body: data)
    }

    public struct StreamError: Error {
        public var status: Int
        public var body: Data
    }

    private static let streamSession: URLSession = {
        let configuration = URLSessionConfiguration.default
        configuration.timeoutIntervalForRequest = 120
        configuration.timeoutIntervalForResource = .greatestFiniteMagnitude
        configuration.httpShouldSetCookies = false
        configuration.httpCookieStorage = nil
        return URLSession(configuration: configuration)
    }()
}

public nonisolated struct MultipartFile: Sendable {
    public let field: String
    public let filename: String
    public let mimeType: String
    public let data: Data

    public init(field: String, filename: String, mimeType: String, data: Data) {
        self.field = field
        self.filename = filename
        self.mimeType = mimeType
        self.data = data
    }

    static func body(boundary: String, fields: [(String, String)], files: [MultipartFile]) -> Data {
        var body = Data()
        for (name, value) in fields {
            body.append(Data("--\(boundary)\r\nContent-Disposition: form-data; name=\"\(name)\"\r\n\r\n\(value)\r\n".utf8))
        }
        for file in files {
            body.append(Data("--\(boundary)\r\nContent-Disposition: form-data; name=\"\(file.field)\"; filename=\"\(file.filename)\"\r\n".utf8))
            body.append(Data("Content-Type: \(file.mimeType)\r\n\r\n".utf8))
            body.append(file.data)
            body.append(Data("\r\n".utf8))
        }
        body.append(Data("--\(boundary)--\r\n".utf8))
        return body
    }
}
