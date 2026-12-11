import Foundation
@testable import Parchment
import Testing

struct LinkFormatTests {
    private struct Table: Decodable {
        struct Row: Decodable {
            var name: String
            var input: String
            var path: String
        }

        var links: [Row]
    }

    /// The table the web and Android read too; the Simulator can read the checkout.
    private static let table: Table = {
        let url = URL(fileURLWithPath: #filePath).deletingLastPathComponent()
            .appending(path: "../../web/src/test/fixtures/links/links.json")
        return try! JSONDecoder().decode(Table.self, from: Data(contentsOf: url))
    }()

    @Test func opensEveryLinkInTheSharedTable() {
        for row in Self.table.links {
            let path = LinkFormat.path(row.input)
            #expect(path == row.path, "\(row.name)")
            if case .notFound = RouteParser.route(from: path) { Issue.record("\(row.name) doesn't route") }
        }
    }

    @Test func leavesTheAppsOwnPathsToTheRouter() {
        #expect(LinkFormat.formatPath("/search?q=tacos") == nil)
        #expect(LinkFormat.formatPath("/place?query=Park") == nil)
    }

    @Test func universalLinksClaimTheFormat() {
        #expect(UniversalLinks.path(URL(string: "https://map.parchment.app/dir/?api=1&destination=1,2")!) == "/dir/?api=1&destination=1,2")
        #expect(UniversalLinks.path(URL(string: "https://map.parchment.app/@35.2,-80.8,14z")!) == "/@35.2,-80.8,14z")
    }
}
