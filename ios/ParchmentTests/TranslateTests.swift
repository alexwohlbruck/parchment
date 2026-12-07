import Testing
@testable import Parchment

/// The vue-i18n rules `t()` follows (00b).
struct TranslateTests {
    @Test func fillsNamedAndListPlaceholders() {
        #expect(Translate.format("Removed {name} from {collection}", ["name": "Café", "collection": "Food"]) == "Removed Café from Food")
        #expect(Translate.format("{0} and {1}", ["0": "a", "1": "b"]) == "a and b")
        #expect(Translate.format("Keep {missing}", [:]) == "Keep {missing}")
    }

    @Test func choosesPluralsByCount() {
        #expect(Translate.format("one place | {count} places", count: 1) == "one place")
        #expect(Translate.format("one place | {count} places", count: 3) == "3 places")
        #expect(Translate.format("none | one | {n} many", count: 0) == "none")
        #expect(Translate.format("none | one | {n} many", count: 1) == "one")
        #expect(Translate.format("none | one | {n} many", count: 5) == "5 many")
    }

    @Test func followsLinkedMessages() {
        #expect(Translate.format("Go to @:general.save", lookup: { $0 == "general.save" ? "Save" : nil }) == "Go to Save")
    }
}
