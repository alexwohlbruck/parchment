import CoreGraphics
import Testing
@testable import Parchment

struct GuidanceDashTests {
    @Test(arguments: [(1366.0, 416.0), (1032.0, 416.0), (900.0, 396.0), (744.0, 327.36)])
    func columnIsTheWebsMinOf26RemAnd44Vw(_ window: CGFloat, _ width: CGFloat) {
        #expect(abs(GuidanceDash.columnWidth(window: window) - width) < 0.001)
    }

    @Test func contentSitsInsideTheLeadingInset() {
        #expect(GuidanceDash.contentWidth(window: 1366, safeLeading: 0) == 400)
        #expect(GuidanceDash.contentWidth(window: 1366, safeLeading: 20) == 380)
    }

    @Test func roomyFrom600Tall() {
        #expect(GuidanceDash.isRoomy(height: 1024))
        #expect(GuidanceDash.isRoomy(height: 600))
        #expect(!GuidanceDash.isRoomy(height: 500))
    }

    @Test func openSheetStopsShortOfTheBanner() {
        #expect(GuidanceDash.expandedHeight(window: 1024, ceiling: 240, safeBottom: 20, mapPanel: false) == 728)
    }

    @Test func mapPanelsLeaveTheRestOfTheWindowForTheMap() {
        #expect(GuidanceDash.expandedHeight(window: 1024, ceiling: 240, safeBottom: 20, mapPanel: true) == 1024 * 0.6)
    }

    @Test func openSheetKeepsAUsableHeightUnderATallBanner() {
        #expect(GuidanceDash.expandedHeight(window: 500, ceiling: 420, safeBottom: 0, mapPanel: false) == 160)
    }
}
