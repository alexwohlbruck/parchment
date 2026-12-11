import Foundation
@testable import Parchment
@testable import ParchmentKit
import Testing

struct MessageFormatTests {
    private struct Fixture {
        let messages: [String: [String: String]]
        let cases: [[String: Any]]
    }

    private static func loadFixture() throws -> Fixture {
        let root = URL(fileURLWithPath: #filePath).deletingLastPathComponent().deletingLastPathComponent().deletingLastPathComponent()
        let data = try Data(contentsOf: root.appendingPathComponent("scripts/native/i18n-cases.json"))
        let json = try #require(try JSONSerialization.jsonObject(with: data) as? [String: Any])
        return Fixture(
            messages: try #require(json["messages"] as? [String: [String: String]]),
            cases: try #require(json["cases"] as? [[String: Any]])
        )
    }

    @Test func matchesVueI18nOutput() throws {
        let fixture = try Self.loadFixture()
        #expect(fixture.cases.count >= 40)
        for testCase in fixture.cases {
            let locale = try #require(testCase["locale"] as? String)
            let key = try #require(testCase["key"] as? String)
            let output = MessageFormat.format(
                try #require(testCase["value"] as? String),
                named: testCase["named"] as? [String: Any] ?? [:],
                list: testCase["list"] as? [Any] ?? [],
                count: (testCase["count"] as? NSNumber)?.intValue,
                resolve: { fixture.messages[locale]?[$0] }
            )
            #expect(output == testCase["expected"] as? String, "\(locale) \(key) \(testCase)")
        }
    }
}
