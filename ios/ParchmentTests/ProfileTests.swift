import Foundation
import Testing
@testable import Parchment

struct ProfileTests {
    @Test func saveNeedsAChange() {
        #expect(!NameValidation.canSave(first: "Ada", last: "Lovelace", savedFirst: "Ada", savedLast: "Lovelace"))
        #expect(NameValidation.canSave(first: "Ada", last: "King", savedFirst: "Ada", savedLast: "Lovelace"))
    }

    @Test func saveNeedsOneNameAndNoLongOnes() {
        #expect(!NameValidation.canSave(first: " ", last: "", savedFirst: "Ada", savedLast: nil))
        #expect(NameValidation.canSave(first: "", last: "Lovelace", savedFirst: "Ada", savedLast: "Lovelace"))
        #expect(!NameValidation.canSave(first: String(repeating: "a", count: 65), last: "", savedFirst: nil, savedLast: nil))
        #expect(NameValidation.canSave(first: String(repeating: "a", count: 64), last: "", savedFirst: nil, savedLast: nil))
    }

    @Test func clearedNamesAreSentAsNull() throws {
        let json = try JSONEncoder().encode(ProfileUpdate(firstName: "  Ada ", lastName: " "))
        let object = try #require(try JSONSerialization.jsonObject(with: json) as? [String: Any])
        #expect(object["firstName"] as? String == "Ada")
        #expect(object["lastName"] is NSNull)
    }

    @Test func deviceIdIsMadeOnceAndKept() {
        let defaults = UserDefaults(suiteName: #function)!
        defaults.removePersistentDomain(forName: #function)
        let id = DeviceId.get(defaults)
        #expect(id.count == 36)
        #expect(DeviceId.get(defaults) == id)
        #expect(defaults.string(forKey: "parchment-device-id") == id)
    }
}
