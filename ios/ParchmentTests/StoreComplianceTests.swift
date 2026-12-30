import Foundation
@testable import Parchment
@testable import ParchmentKit
import Testing

struct StoreComplianceTests {
    @Test func aLockedFeatureNamesItsPlanWithoutAPurchaseCallToAction() {
        #expect(LockedFeature.note(.basic) == "Available on Parchment Basic")
        #expect(LockedFeature.note(.premium) == "Available on Parchment Premium")
        for note in [LockedFeature.note(.basic), LockedFeature.note(.premium)] {
            #expect(!note.localizedCaseInsensitiveContains("upgrade"))
            #expect(!note.contains("$") && !note.contains("http"))
        }
    }
}

struct ModerationTests {
    private let review = AttributedValue(value: Review(id: "rev-1", text: "Great", authorName: " Sam ", url: "https://m.test/1"),
                                         sourceId: "mangrove")

    @Test func authorKeysMatchTheServer() {
        #expect(AuthorKey.parchment("Sam@Peer.test") == "parchment:sam@peer.test")
        #expect(AuthorKey.review(review) == "mangrove:Sam")
        #expect(AuthorKey.review(AttributedValue(value: Review(id: "t", text: "ok"), sourceId: "foursquare")) == nil)
        let note = OsmNote(id: 4, lat: 0, lng: 0, status: .open,
                           comments: [OsmNoteComment(date: "", uid: 7, user: "mapper", text: "Pothole")], createdAt: "")
        #expect(AuthorKey.note(note) == "osm:7")
    }

    @Test func aReviewReportCarriesWhatTheReporterSaw() {
        let target = ReportTarget.review(review, placeId: "osm/node/1", placeName: "Cafe")
        #expect(target.contentId == "mangrove:rev-1")
        #expect(target.authorKey == "mangrove:Sam")
        #expect(target.context == .init(text: "Great", authorName: " Sam ", placeId: "osm/node/1", placeName: "Cafe",
                                        url: "https://m.test/1"))
    }

    @Test func anAskAnswerHasNoAuthorToBlock() {
        let target = ReportTarget.askAnswer(id: "ask-1", text: "Try the park", question: "Where to walk?")
        #expect(target.authorKey == nil)
        #expect(target.context.text == "Q: Where to walk?\n\nA: Try the park")
    }

    @Test func blockedRowsNameTheirService() {
        #expect(AuthorSource.name("osm:4211") == "OpenStreetMap")
        #expect(AuthorSource.name("foursquare:Kim") == "Foursquare")
    }

    @Test @MainActor func blockingHidesTheAuthorAtOnce() async throws {
        let (api, _) = StubServer.client { request in
            request.httpMethod == "POST"
                ? .init(json: #"{"block":{"id":"b1","authorKey":"osm:7","label":"mapper","createdAt":"2026-12-01T00:00:00Z"}}"#)
                : .init(status: 204)
        }
        let store = BlocksStore(service: ModerationService(api: api))
        try await store.block(authorKey: "osm:7", label: "mapper")
        #expect(store.isBlocked("osm:7"))
        try await store.unblock(store.blocks[0])
        #expect(!store.isBlocked("osm:7"))
    }

    @Test @MainActor func reportedContentHidesFromTheReporter() async throws {
        let (api, _) = StubServer.client { request in
            request.httpMethod == "POST"
                ? .init(status: 201, json: #"{"id":"rep-1"}"#)
                : .init(json: #"{"blocks":[],"reported":["note:4"]}"#)
        }
        let store = BlocksStore(service: ModerationService(api: api))
        await store.refresh()
        let note = OsmNote(id: 4, lat: 0, lng: 0, status: .open, comments: [], createdAt: "")
        #expect(store.isHidden(.note(note)))

        let target = ReportTarget.review(review, placeId: nil, placeName: nil)
        #expect(target.contentKey == "review:mangrove:rev-1")
        #expect(!store.isHidden(target))
        try await store.report(target, reason: .spam, details: "")
        #expect(store.isHidden(target))
    }
}

struct AccountDeletionTests {
    let server = URL(string: "http://localhost:5000")!
    let user = #"{"id":"1","email":"magellan@parchment.app","firstName":null,"lastName":null,"alias":null,"picture":null}"#

    @MainActor private func signedIn(deleteStatus: Int) async throws -> (AuthStore, MemorySessionStorage, () -> URLRequest?) {
        let storage = MemorySessionStorage()
        var deletion: URLRequest?
        let (api, _) = StubServer.client { [user] request in
            if request.httpMethod == "DELETE", request.url?.path.hasSuffix("users/me") == true {
                deletion = request
                return .init(status: deleteStatus, json: deleteStatus == 204 ? nil : #"{"message":"no"}"#)
            }
            return .init(json: #"{"token":"tok","user":\#(user)}"#)
        }
        api.baseURL = server
        let scope = AccountScope(paths: temporaryPaths(), secure: MemorySecureStore())
        let realtime = RealtimeService(mintTicket: { _ in "t" }, isOffline: { true })
        let auth = AuthStore(server: server, storage: storage, api: api, defaults: ephemeralDefaults(), scope: scope, realtime: realtime)
        try await auth.signIn(email: "magellan@parchment.app", code: "12345678")
        return (auth, storage, { deletion })
    }

    @Test @MainActor func deletingSignsOutAndForgetsTheSession() async throws {
        let (auth, storage, request) = try await signedIn(deleteStatus: 204)
        try await auth.deleteAccount(code: "12345678")
        #expect(!auth.isSignedIn)
        #expect(auth.me == nil)
        #expect(storage.tokens.isEmpty)
        let body = try #require(request()?.httpBodyStream.map(Data.init(reading:)) ?? request()?.httpBody)
        let json = try #require(try JSONSerialization.jsonObject(with: body) as? [String: Any])
        #expect(json["confirm"] as? String == "delete-my-account")
        #expect(json["code"] as? String == "12345678")
    }

    @Test @MainActor func aFailedStepUpKeepsTheAccount() async throws {
        let (auth, _, _) = try await signedIn(deleteStatus: 403)
        await #expect(throws: AuthStore.DeletionFailure.self) { try await auth.deleteAccount(code: "00000000") }
    }
}

private extension Data {
    init(reading stream: InputStream) {
        self.init()
        stream.open()
        defer { stream.close() }
        var buffer = [UInt8](repeating: 0, count: 4096)
        while stream.hasBytesAvailable {
            let count = stream.read(&buffer, maxLength: buffer.count)
            guard count > 0 else { break }
            append(buffer, count: count)
        }
    }
}
