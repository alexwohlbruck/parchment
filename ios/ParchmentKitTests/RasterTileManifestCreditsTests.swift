import Foundation
import Testing
@testable import ParchmentKit

struct RasterTileManifestCreditsTests {
    private func decode(_ extra: String) throws -> RasterTileManifest {
        let json = #"{"version":"v","variants":["watch-dark"],"tileSize":256,"scales":[2],"minZoom":0,"maxZoom":18,"template":"/t","background":{},"attribution":"© OpenStreetMap contributors"\#(extra)}"#
        return try JSONDecoder().decode(RasterTileManifest.self, from: Data(json.utf8))
    }

    @Test func listsEveryCredit() throws {
        #expect(try decode(#","credits":["© OpenStreetMap contributors","© MapTiler"]"#).creditLines == ["© OpenStreetMap contributors", "© MapTiler"])
    }

    @Test func fallsBackToTheAttributionFromAnOlderServer() throws {
        #expect(try decode("").creditLines == ["© OpenStreetMap contributors"])
    }
}
