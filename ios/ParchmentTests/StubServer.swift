import Foundation
@testable import Parchment
@testable import ParchmentKit

/// Answers `ApiClient` requests in tests without a network. Each client gets its own stub.
nonisolated final class StubServer: URLProtocol, @unchecked Sendable {
    struct Reply: Sendable {
        var status = 200
        var json: String?
        var headers: [String: String] = [:]
    }

    final class Stub: @unchecked Sendable {
        let reply: (URLRequest) -> Reply
        var requests: [URLRequest] = []
        init(reply: @escaping (URLRequest) -> Reply) { self.reply = reply }
    }

    private static let header = "X-Stub"
    nonisolated(unsafe) private static var stubs: [String: Stub] = [:]
    private static let lock = NSLock()

    @MainActor static func client(answering reply: @escaping (URLRequest) -> Reply) -> (ApiClient, Stub) {
        let (configuration, stub) = configuration(answering: reply)
        return (ApiClient(configuration: configuration), stub)
    }

    static func session(answering reply: @escaping (URLRequest) -> Reply) -> (URLSession, Stub) {
        let (configuration, stub) = configuration(answering: reply)
        return (URLSession(configuration: configuration), stub)
    }

    private static func configuration(answering reply: @escaping (URLRequest) -> Reply) -> (URLSessionConfiguration, Stub) {
        let id = UUID().uuidString
        let stub = Stub(reply: reply)
        lock.withLock { stubs[id] = stub }
        let configuration = URLSessionConfiguration.ephemeral
        configuration.protocolClasses = [StubServer.self]
        configuration.httpAdditionalHeaders = [header: id]
        return (configuration, stub)
    }

    override class func canInit(with request: URLRequest) -> Bool { true }
    override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }

    override func startLoading() {
        let id = request.value(forHTTPHeaderField: Self.header) ?? ""
        let stub = Self.lock.withLock { Self.stubs[id] }!
        stub.requests.append(request)
        let reply = stub.reply(request)
        var headers = reply.headers
        if reply.json != nil { headers["Content-Type"] = "application/json" }
        let response = HTTPURLResponse(url: request.url!, statusCode: reply.status, httpVersion: "HTTP/1.1", headerFields: headers)!
        client?.urlProtocol(self, didReceive: response, cacheStoragePolicy: .notAllowed)
        if let json = reply.json { client?.urlProtocol(self, didLoad: Data(json.utf8)) }
        client?.urlProtocolDidFinishLoading(self)
    }

    override func stopLoading() {}
}

final class MemorySessionStorage: SessionStorage {
    var tokens: [URL: String] = [:]
    func token(for server: URL) -> String? { tokens[server] }
    func setToken(_ token: String?, for server: URL) { tokens[server] = token }
}

func ephemeralDefaults() -> UserDefaults {
    let name = "test-\(UUID().uuidString)"
    let defaults = UserDefaults(suiteName: name)!
    defaults.removePersistentDomain(forName: name)
    return defaults
}

extension URLRequest {
    /// URLProtocol hands over uploads as a stream.
    var bodyData: Data {
        if let httpBody { return httpBody }
        guard let stream = httpBodyStream else { return Data() }
        stream.open()
        defer { stream.close() }
        var data = Data()
        var buffer = [UInt8](repeating: 0, count: 4096)
        while stream.hasBytesAvailable {
            let count = stream.read(&buffer, maxLength: buffer.count)
            if count <= 0 { break }
            data.append(buffer, count: count)
        }
        return data
    }
}
