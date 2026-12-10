import Foundation
@testable import Parchment
@testable import ParchmentKit
import Testing

/// The server's `mangrove` tests and `mangrove-review.service.test.ts`'s request shapes, against the ports.
struct MangroveReviewTests {
    private let sub = "geo:1,2?q=Cafe&u=50"
    private let session = MangroveSession(token: "tok", reviewerId: "r1", publicKey: "PEM", expiresAt: .distantFuture)
    private let input = ReviewInput(rating: 80, opinion: " Lovely ", nickname: " ana ", osmId: "node/1")

    private static func body(_ request: URLRequest) -> [String: Any]? {
        var data = request.httpBody
        if data == nil, let stream = request.httpBodyStream {
            stream.open()
            defer { stream.close() }
            var buffer = [UInt8](repeating: 0, count: 4096)
            var collected = Data()
            while stream.hasBytesAvailable {
                let read = stream.read(&buffer, maxLength: buffer.count)
                if read <= 0 { break }
                collected.append(buffer, count: read)
            }
            data = collected
        }
        return data.flatMap { try? JSONSerialization.jsonObject(with: $0) as? [String: Any] }
    }

    private func service(_ reply: @escaping (URLRequest) -> StubServer.Reply = { _ in .init(json: #"{"jwt":"j.w.t"}"#) })
        -> (MangroveReviewService, StubServer.Stub) {
        let (session, stub) = StubServer.session(answering: reply)
        return (MangroveReviewService(session: session), stub)
    }

    @Test func subject() {
        #expect(MangroveSubject.subject(name: "Café & Bar", lat: 35.2271, lng: -80.8431) == "geo:35.2271,-80.8431?q=Caf%C3%A9%20%26%20Bar&u=50")
        #expect(MangroveSubject.escapeGeo("geo:1,2?q=Caf%C3%A9%20%26%20Bar&u=50") == "geo:1,2?q=Caf%C3%A9%20%26%20Bar&u=50")
        #expect(MangroveSubject.escapeGeo("https://example.com") == "https://example.com")
    }

    @Test func originalSignature() {
        #expect(MangroveSubject.originalSignature(signature: "edit-sig", sub: "urn:maresi:orig-sig", action: "edit") == "orig-sig")
        #expect(MangroveSubject.originalSignature(signature: "sig", sub: sub, action: nil) == "sig")
    }

    @Test func loginAndCallback() {
        let url = MangroveReviewService.loginURL(clientId: "client", provider: .osm, state: "s1").absoluteString
        #expect(url == "https://signer.mangrove.reviews/auth/login?client_id=client&redirect_uri=https%3A%2F%2Fmap.parchment.app%2Foauth%2Fmangrove.html&provider=osm&state=s1")
        let callback = MangroveReviewService.parseCallback(URL(string: "https://map.parchment.app/oauth/mangrove.html#session_token=tok&reviewer_id=r1&did=did%3Aplc%3Aabc&state=s1")!)
        #expect(callback?.token == "tok" && callback?.reviewerId == "r1" && callback?.did == "did:plc:abc" && callback?.state == "s1")
        #expect(MangroveReviewService.parseCallback(URL(string: "https://map.parchment.app/oauth/mangrove.html#error=denied")!) == nil)
    }

    @Test func signsANewReviewWithParchmentAsTheClient() async throws {
        let (service, stub) = service()
        try await service.save(session, sub: sub, input: input, existing: nil)
        #expect(stub.requests.map { $0.url!.absoluteString } == ["https://signer.mangrove.reviews/reviews/sign", "https://api.mangrove.reviews/submit/j.w.t"])
        #expect(stub.requests[1].httpMethod == "PUT")
        let body = try #require(Self.body(stub.requests[0]))
        #expect(body["session_token"] as? String == "tok")
        let review = try #require(body["review"] as? [String: Any])
        #expect(review["sub"] as? String == sub && review["rating"] as? Int == 80 && review["opinion"] as? String == "Lovely" && review["action"] == nil)
        let metadata = try #require(review["metadata"] as? [String: String])
        #expect(metadata == ["client_id": "https://parchment.app", "nickname": "ana", "osm_id": "node/1"])
    }

    @Test func editsAndDeletesTheOriginal() async throws {
        let (service, stub) = service()
        try await service.save(session, sub: sub, input: input, existing: OwnReview(signature: "orig", rating: 40, opinion: ""))
        let edit = try #require(Self.body(stub.requests[0])?["review"] as? [String: Any])
        #expect(edit["sub"] as? String == "urn:maresi:orig" && edit["action"] as? String == "edit" && edit["rating"] as? Int == 80)
        try await service.delete(session, signature: "orig")
        let delete = try #require(Self.body(stub.requests[2])?["review"] as? [String: Any])
        #expect(delete["sub"] as? String == "urn:maresi:orig" && delete["action"] as? String == "delete" && delete["rating"] == nil)
    }

    @Test func ownReviewIsTheLatestEditKeyedByTheOriginal() async throws {
        let (service, stub) = service { _ in
            .init(json: #"{"reviews":[{"signature":"edit-sig","payload":{"sub":"urn:maresi:orig-sig","action":"edit","rating":60,"opinion":"Better now","metadata":{"nickname":"ana"}}}]}"#)
        }
        let review = try await service.ownReview(publicKey: "PEM", did: "did:plc:abc", sub: sub)
        #expect(review == OwnReview(signature: "orig-sig", rating: 60, opinion: "Better now", nickname: "ana"))
        let query = URLComponents(url: stub.requests[0].url!, resolvingAgainstBaseURL: false)?.queryItems ?? []
        #expect(query.map(\.name) == ["sub", "did"])
        _ = try await service.ownReview(publicKey: "PEM", did: nil, sub: sub)
        #expect(URLComponents(url: stub.requests[1].url!, resolvingAgainstBaseURL: false)?.queryItems?.last?.name == "kid")
    }

    @Test func refusedRequestsCarryTheirStatus() async {
        let (service, _) = service { _ in .init(status: 401) }
        await #expect(throws: MangroveReviewService.RefusedError(status: 401)) {
            try await service.delete(session, signature: "orig")
        }
    }
}
