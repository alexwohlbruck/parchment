import Testing
@testable import Parchment

struct EmailAddressTests {
    @Test(arguments: ["magellan@parchment.app", " a.b+maps@sub.example.co ", "x_y@domain-name.io"])
    func acceptsAddresses(input: String) {
        #expect(EmailAddress.isValid(input))
    }

    @Test(arguments: ["", "magellan", "magellan@", "@parchment.app", "magellan@parchment", "a b@parchment.app", "a..b@parchment.app", ".a@parchment.app", "a@b@parchment.app"])
    func rejectsOtherInput(input: String) {
        #expect(!EmailAddress.isValid(input))
    }
}
