import CoreGraphics
import Testing
@testable import Parchment

@MainActor
struct MacWindowTests {
    @Test func restoresOnlyTheCardsPage() {
        #expect(WindowRestore.path(for: .collection(id: "c1")) == RouteParser.path(for: .collection(id: "c1")))
        #expect(WindowRestore.path(for: .map) == nil)
        #expect(WindowRestore.path(for: .settings) == nil)
        #expect(WindowRestore.path(for: .street(id: "0")) == nil)
    }
}
