import Foundation
import ParchmentKit

/// The person's session with Mangrove's signer, which holds their key and signs for them.
nonisolated struct MangroveSession: Codable, Sendable, Equatable {
    var token: String
    var reviewerId: String
    var did: String?
    /// PEM public key the signer signs with; identifies the reviewer's reviews.
    var publicKey: String
    /// Display name at the login provider, offered as the review's nickname.
    var accountName: String?
    var expiresAt: Date
}

nonisolated enum MangroveProvider: String, CaseIterable, Sendable {
    case osm, bluesky, google, github, passkey
}

/// The person's latest review of a place.
nonisolated struct OwnReview: Sendable, Equatable {
    /// Signature of the original review, which edits and deletes must target.
    var signature: String
    /// 0–100, as Mangrove stores it.
    var rating: Int
    var opinion: String
    var nickname: String?
}

nonisolated struct ReviewInput: Sendable, Equatable {
    var rating: Int
    var opinion: String
    var nickname: String
    var osmId: String?
}

/// `services/place/mangrove-review.service.ts`, as plain HTTP from the `mangrove-reviews` package's signer and reviewer
/// calls. There's no private key on the device: the signer signs.
final class MangroveReviewService: Sendable {
    static let shared = MangroveReviewService()

    static let signer = URL(string: "https://signer.mangrove.reviews")!
    static let api = URL(string: "https://api.mangrove.reviews")!
    static let clientId = "https://parchment.app"
    /// The web's static callback page, opened in the app through its associated domain.
    static let callbackHost = "map.parchment.app"
    static let callbackPath = "/oauth/mangrove.html"
    static let sessionLifetime: TimeInterval = 24 * 60 * 60

    nonisolated struct RefusedError: Error, Equatable {
        let status: Int
    }

    private struct Account: Decodable {
        var publicKey: String
        var did: String?
        var accountName: String?

        private enum CodingKeys: String, CodingKey {
            case publicKey = "public_key", did, accountName = "account_name"
        }
    }

    private struct Signed: Decodable { var jwt: String }

    private struct Payload: Encodable {
        struct Metadata: Encodable {
            var clientId: String
            var nickname: String?
            var osmId: String?

            private enum CodingKeys: String, CodingKey { case clientId = "client_id", nickname, osmId = "osm_id" }
        }

        var sub: String
        var action: String?
        var rating: Int?
        var opinion: String?
        var metadata: Metadata?
    }

    private struct ReviewsResponse: Decodable {
        struct Item: Decodable {
            struct Body: Decodable {
                struct Metadata: Decodable { var nickname: String? }
                var sub: String
                var action: String?
                var rating: Double?
                var opinion: String?
                var metadata: Metadata?
            }
            var signature: String
            var payload: Body
        }
        var reviews: [Item]
    }

    private let session: URLSession

    init(session: URLSession = .shared) {
        self.session = session
    }

    /// The signer's login page for a provider; it returns to the callback with the session in the fragment.
    static func loginURL(clientId: String, provider: MangroveProvider, state: String) -> URL {
        let redirect = "https://\(callbackHost)\(callbackPath)"
        return URL(string: WebLink.build("\(signer.absoluteString)/auth/login", [
            ("client_id", clientId), ("redirect_uri", redirect), ("provider", provider.rawValue), ("state", state),
        ]))!
    }

    /// The session, reviewer, DID and state in a callback URL's fragment.
    static func parseCallback(_ url: URL) -> (token: String, reviewerId: String, did: String?, state: String?)? {
        guard let fragment = url.fragment, let items = URLComponents(string: "x:?\(fragment)")?.queryItems else { return nil }
        let value = { (name: String) in items.first { $0.name == name }?.value?.nilIfEmpty }
        guard let token = value("session_token"), let reviewer = value("reviewer_id") else { return nil }
        return (token, reviewer, value("did"), value("state"))
    }

    /// Completes a sign-in from the signer's callback: the account's key and name, and a 24-hour session.
    func session(token: String, reviewerId: String, did: String?, now: Date = .now) async throws -> MangroveSession {
        let account: Account = try await send(Self.signer.appending(path: "account"), method: "POST", body: ["session_token": token])
        return MangroveSession(token: token, reviewerId: reviewerId, did: account.did ?? did, publicKey: account.publicKey,
                               accountName: account.accountName, expiresAt: now.addingTimeInterval(Self.sessionLifetime))
    }

    func revoke(_ session: MangroveSession) async {
        _ = try? await request(Self.signer.appending(path: "auth/revoke"), method: "POST", body: ["session_token": session.token])
    }

    func ownReview(publicKey: String, did: String?, sub: String) async throws -> OwnReview? {
        let author = did.map { ("did", $0) } ?? ("kid", publicKey)
        let url = URL(string: WebLink.build("\(Self.api.absoluteString)/reviews", [("sub", MangroveSubject.escapeGeo(sub)), author]))!
        let response: ReviewsResponse = try await send(url, method: "GET")
        guard let latest = response.reviews.first else { return nil }
        let payload = latest.payload
        return OwnReview(signature: MangroveSubject.originalSignature(signature: latest.signature, sub: payload.sub, action: payload.action),
                         rating: Int(payload.rating ?? 0), opinion: payload.opinion ?? "", nickname: payload.metadata?.nickname)
    }

    func save(_ session: MangroveSession, sub: String, input: ReviewInput, existing: OwnReview?) async throws {
        let metadata = Payload.Metadata(clientId: Self.clientId, nickname: input.nickname.trimmingCharacters(in: .whitespacesAndNewlines).nilIfEmpty,
                                        osmId: input.osmId)
        let opinion = input.opinion.trimmingCharacters(in: .whitespacesAndNewlines).nilIfEmpty
        let payload = existing.map {
            Payload(sub: "urn:maresi:\($0.signature)", action: "edit", rating: input.rating, opinion: opinion, metadata: metadata)
        } ?? Payload(sub: sub, rating: input.rating, opinion: opinion, metadata: metadata)
        try await signAndSubmit(session, payload)
    }

    func delete(_ session: MangroveSession, signature: String) async throws {
        try await signAndSubmit(session, Payload(sub: "urn:maresi:\(signature)", action: "delete"))
    }

    private func signAndSubmit(_ session: MangroveSession, _ payload: Payload) async throws {
        struct SignRequest: Encodable {
            var sessionToken: String
            var review: Payload
            private enum CodingKeys: String, CodingKey { case sessionToken = "session_token", review }
        }
        let signed: Signed = try await send(Self.signer.appending(path: "reviews/sign"), method: "POST",
                                            body: SignRequest(sessionToken: session.token, review: payload))
        _ = try await request(Self.api.appending(path: "submit").appending(path: signed.jwt), method: "PUT")
    }

    private func send<Reply: Decodable>(_ url: URL, method: String, body: (some Encodable)? = nil as String?) async throws -> Reply {
        try JSONDecoder().decode(Reply.self, from: try await request(url, method: method, body: body))
    }

    /// The reply's body; a refused request throws its status.
    private func request(_ url: URL, method: String, body: (some Encodable)? = nil as String?) async throws -> Data {
        var request = URLRequest(url: url)
        request.httpMethod = method
        request.setValue("application/json", forHTTPHeaderField: "Accept")
        if let body {
            request.setValue("application/json", forHTTPHeaderField: "Content-Type")
            request.httpBody = try JSONEncoder().encode(body)
        }
        let (data, response) = try await session.data(for: request)
        let status = (response as? HTTPURLResponse)?.statusCode ?? 0
        guard (200..<300).contains(status) else { throw RefusedError(status: status) }
        return data
    }
}
