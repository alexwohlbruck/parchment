import Foundation
import Testing
@testable import Parchment

struct WebAuthnTests {
    @Test func base64URLRoundTrips() {
        let data = Data([0xfb, 0xff, 0xfe, 0x00, 0x10])
        let encoded = Base64URL.encode(data)
        #expect(encoded == "-__-ABA")
        #expect(Base64URL.decode(encoded) == data)
    }

    @Test func decodesServerOptionsWithPrf() throws {
        let json = #"{"challenge":"YWJj","allowCredentials":[],"userVerification":"required","extensions":{"prf":{"eval":{"first":"c2FsdA"}}}}"#
        let options = try JSONDecoder().decode(WebAuthn.RequestOptions.self, from: Data(json.utf8))
        #expect(Base64URL.decode(options.challenge) == Data("abc".utf8))
        #expect(options.extensions?.prf?.eval?.first == "c2FsdA")
    }

    @Test func passkeysOnlyOnLinkedServers() {
        #expect(PasskeyDomain.relyingParty(for: URL(string: "https://api.parchment.app")!) == "map.parchment.app")
        #expect(PasskeyDomain.relyingParty(for: URL(string: "http://localhost:5000")!) == nil)
    }
}
