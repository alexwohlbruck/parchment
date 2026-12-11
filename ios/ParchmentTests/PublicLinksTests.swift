import Foundation
@testable import Parchment
@testable import ParchmentKit
import Testing

/// 13h: the link shapes, which links the app claims, and that a public read never carries or ends a session.
struct PublicLinksTests {
    let production = URL(string: "https://api.parchment.app")!
    let local = URL(string: "http://localhost:5000")!
    let web = URL(string: "https://map.parchment.app")!

    @Test func buildsEachLinkShapeOnTheWebOrigin() {
        #expect(PublicLinks.url(.collection, token: "abc", origin: web).absoluteString == "https://map.parchment.app/shared/abc")
        #expect(PublicLinks.url(.route, token: "abc", origin: web).absoluteString == "https://map.parchment.app/r/abc")
        #expect(PublicLinks.url(.canvas, token: "abc", origin: URL(string: "https://map.parchment.app/")!).absoluteString
            == "https://map.parchment.app/c/abc")
        #expect(ServerPreset.webOrigin(for: production) == web)
    }

    @Test func claimsCollectionAndRouteLinksOnKnownOriginsOnly() {
        #expect(PublicLinks.claimedPath(URL(string: "https://map.parchment.app/shared/tok_-1")!) == "/shared/tok_-1")
        #expect(PublicLinks.claimedPath(URL(string: "https://map.parchment.app/r/tok")!) == "/r/tok")
        #expect(PublicLinks.claimedPath(URL(string: "https://map.parchment.app/c/tok")!) == "/c/tok")
        #expect(PublicLinks.claimedPath(URL(string: "https://map.parchment.app/place/node/1")!) == nil)
        #expect(PublicLinks.claimedPath(URL(string: "https://maps.example.org/shared/tok")!) == nil)
        #expect(PublicLinks.claimedPath(URL(string: "http://map.parchment.app/shared/tok")!) == nil)
    }

    @Test func asksProductionForItsLinksAndTheSelectedServerForInAppPaths() {
        #expect(PublicLinks.server(forWebOrigin: "map.parchment.app", selected: local) == production)
        #expect(PublicLinks.server(forWebOrigin: nil, selected: local) == local)
        #expect(PublicLinks.server(forWebOrigin: "maps.example.org", selected: local) == nil)
    }

    @Test func parsesThePublicPaths() {
        #expect(RouteParser.route(from: "/shared/tok") == .collectionPublic(token: "tok"))
        #expect(RouteParser.route(from: "/r/tok") == .routePublic(token: "tok"))
        #expect(AppRoute.collectionPublic(token: "t").isPublicLink)
        #expect(AppRoute.routePublic(token: "t").isPublicLink)
        #expect(RouteParser.route(from: "/c/tok") == .canvasPublic(token: "tok"))
        #expect(AppRoute.canvasPublic(token: "t").isPublicLink)
        #expect(!AppRoute.collection(id: "c").isPublicLink)
    }

    @Test @MainActor func aPublicReadSendsNoSessionAndA401EndsNone() async {
        let (api, stub) = StubServer.client { _ in .init(status: 401, json: #"{"message":"Unauthorized"}"#) }
        api.setSessionToken("prod-token", for: production)
        var unauthorized: URL?
        api.onUnauthorized = { unauthorized = $0 }

        await #expect(throws: ApiError.status(401, message: "Unauthorized")) {
            let _: JSONValue = try await api.getAnonymous("public/routes/tok", server: production)
        }
        #expect(stub.requests[0].value(forHTTPHeaderField: "Authorization") == nil)
        #expect(unauthorized == nil)
    }

    @Test @MainActor func aGoneLinkReadsAsGone() async {
        let (api, _) = StubServer.client { _ in .init(status: 404, json: #"{"message":"Not found"}"#) }
        guard case .gone = await PublicLinksService(api: api).collection(token: "tok", server: production) else {
            Issue.record("expected gone")
            return
        }
    }

    @Test @MainActor func aSharedCollectionComesBackWithItsPlaces() async {
        let (api, _) = StubServer.client { _ in
            .init(json: #"{"collection":{"id":"c1","scheme":"server-key","name":"Coffee"},"bookmarks":[{"id":"b1","name":"Cafe","lat":1,"lng":2,"externalIds":{}}]}"#)
        }
        guard case .found(let shared) = await PublicLinksService(api: api).collection(token: "tok", server: production) else {
            Issue.record("expected found")
            return
        }
        #expect(shared.collection.name == "Coffee")
        #expect(shared.bookmarks.map(\.id) == ["b1"])
    }
}

struct UniversalLinksTests {
    @Test func opensTheWebAppsPagesWithTheirQuery() {
        #expect(UniversalLinks.path(URL(string: "https://map.parchment.app/place/node/1")!) == "/place/node/1")
        #expect(UniversalLinks.path(URL(string: "https://map.parchment.app/directions?to=35.2%2C-80.8")!) == "/directions?to=35.2%2C-80.8")
        #expect(UniversalLinks.path(URL(string: "https://map.parchment.app/")!) == "/")
        #expect(UniversalLinks.path(URL(string: "https://map.parchment.app/link?code=ABCDEF")!) == "/link?code=ABCDEF")
    }

    @Test func leavesSignInOAuthAndOtherDomainsToTheBrowser() {
        #expect(UniversalLinks.path(URL(string: "https://map.parchment.app/signin")!) == nil)
        #expect(UniversalLinks.path(URL(string: "https://map.parchment.app/oauth/authorize")!) == nil)
        #expect(UniversalLinks.path(URL(string: "https://maps.example.org/place/node/1")!) == nil)
    }

    @Test func everySectionIsInTheSiteAssociation() throws {
        let file = URL(filePath: #filePath).deletingLastPathComponent().appending(path: "../../web/public/.well-known/apple-app-site-association")
        let text = try String(contentsOf: file, encoding: .utf8)
        for section in UniversalLinks.sections { #expect(text.contains("\"/\(section)/*\"") || text.contains("\"/\(section)\"")) }
    }
}
