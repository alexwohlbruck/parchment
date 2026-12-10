import Foundation
@testable import Parchment
@testable import ParchmentKit
import Testing

struct ServerURLTests {
    @Test(arguments: [
        ("https://api.parchment.app", "https://api.parchment.app"),
        ("  http://localhost:5000/ ", "http://localhost:5000"),
        ("HTTPS://maps.example.com/api//", "HTTPS://maps.example.com/api"),
    ])
    func acceptsHttpAddresses(input: String, expected: String) {
        #expect(ServerURL.parse(input)?.absoluteString == expected)
    }

    @Test(arguments: ["", "api.parchment.app", "ftp://files.example.com", "https://", "not a url"])
    func rejectsOtherInput(input: String) {
        #expect(ServerURL.parse(input) == nil)
    }

    @Test(arguments: [
        ("api.parchment.app", ServerURLError.invalid),
        ("not a url", .invalid),
        ("https://", .invalid),
        ("ftp://files.example.com", .unsupportedProtocol),
        ("localhost:5000", .unsupportedProtocol),
    ])
    func explainsRejections(input: String, error: ServerURLError) {
        #expect(throws: error) { try ServerURL.validate(input).get() }
    }

    @Test func displayDropsScheme() {
        #expect(ServerURL.display(URL(string: "http://localhost:5000")!) == "localhost:5000")
        #expect(ServerURL.display(URL(string: "https://maps.example.com/api")!) == "maps.example.com/api")
    }
}
