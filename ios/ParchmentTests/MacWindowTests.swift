import CoreGraphics
import Testing
@testable import Parchment

@MainActor
struct MacWindowTests {
    @Test func cardWidthStaysInItsRangeAndUnderTwoFifthsOfTheWindow() {
        #expect(FloatingSheetMetrics.resizedWidth(200, window: 1440) == 300)
        #expect(FloatingSheetMetrics.resizedWidth(420, window: 1440) == 420)
        #expect(FloatingSheetMetrics.resizedWidth(900, window: 1440) == 560)
        #expect(FloatingSheetMetrics.resizedWidth(420, window: 900) == 360)
        #expect(FloatingSheetMetrics.resizedWidth(420, window: 800) == 320)
    }

    @Test func restoresOnlyTheCardsPage() {
        #expect(WindowRestore.path(for: .collection(id: "c1")) == RouteParser.path(for: .collection(id: "c1")))
        #expect(WindowRestore.path(for: .map) == nil)
        #expect(WindowRestore.path(for: .settings) == nil)
        #expect(WindowRestore.path(for: .street(id: "0")) == nil)
    }
}
