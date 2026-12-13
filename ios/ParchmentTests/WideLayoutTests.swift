import CoreGraphics
import Testing
@testable import Parchment

struct WideLayoutTests {
    private typealias Metrics = FloatingSheetMetrics

    @Test func regularWidthIsWide() {
        #expect(LayoutMode(regularWidth: true) == .wide)
        #expect(LayoutMode(regularWidth: false) == .phone)
    }

    @Test(arguments: [(1376.0, 375.0), (1100.0, 375.0), (1032.0, 320.0), (694.0, 320.0)])
    func cardIsAppleMapsWidthForTheWindow(_ window: CGFloat, _ width: CGFloat) {
        #expect(Metrics.width(window: window) == width)
    }

    @Test func halfIsMeasuredWhenKnownAndKeptBetweenPeekAndFull() {
        #expect(Metrics.Heights(peek: 72, half: 300, available: 900).half == 300)
        #expect(Metrics.Heights(peek: 72, half: nil, available: 900).half == 450)
        #expect(Metrics.Heights(peek: 72, half: 2000, available: 900).half == 900)
        #expect(Metrics.Heights(peek: 72, half: 10, available: 900).half == 72)
    }

    @Test func aDragSettlesOnTheNearestHeight() {
        let heights = Metrics.Heights(peek: 72, half: 400, available: 900)
        #expect(heights.settle(projected: 100) == .peek)
        #expect(heights.settle(projected: 520) == .half)
        #expect(heights.settle(projected: 1200) == .full)
    }

    @Test func liftingTheContentCarriesTheCardToFull() {
        let heights = Metrics.Heights(peek: 72, half: 400, available: 900)
        #expect(heights.settleScroll(from: .half, height: 430, expanding: true, velocity: 0) == .full)
        #expect(heights.settleScroll(from: .peek, height: 90, expanding: true, velocity: -200) == .full)
        #expect(heights.settleScroll(from: .half, height: 420, expanding: true, velocity: 400) == .half)
    }

    @Test func pullingTheContentDownSettlesBySpeedButNeverRises() {
        let heights = Metrics.Heights(peek: 72, half: 400, available: 900)
        #expect(heights.settleScroll(from: .full, height: 860, expanding: false, velocity: 100) == .full)
        #expect(heights.settleScroll(from: .full, height: 700, expanding: false, velocity: 1500) == .half)
        #expect(heights.settleScroll(from: .half, height: 380, expanding: false, velocity: 2000) == .peek)
        #expect(heights.settleScroll(from: .half, height: 390, expanding: false, velocity: -3000) == .half)
    }

    @Test func detentsStepWithinRange() {
        #expect(Metrics.Detent.peek.raised == .half)
        #expect(Metrics.Detent.full.raised == .full)
        #expect(Metrics.Detent.peek.lowered == .peek)
    }

    @Test func aSideCardTakesOnlyTheLeadingEdge() {
        #expect(Metrics.mapPadding(width: 320, safeLeading: 0) == .init(leading: 344, bottom: 0))
        #expect(Metrics.mapPadding(width: 375, safeLeading: 10) == .init(leading: 409, bottom: 0))
    }

    @Test func theHomeIndicatorsOverlapIsRoomInsideTheCard() {
        #expect(Metrics.bottomRoom(safeBottom: 34) == 22)
        #expect(Metrics.bottomRoom(safeBottom: 20) == 8)
        #expect(Metrics.bottomRoom(safeBottom: 0) == 0)
    }

    @Test func zoomButtonsDefaultToTheLayoutUntilChosen() {
        #expect(LayoutMode.wide.zoomControlShown(chosen: nil))
        #expect(!LayoutMode.phone.zoomControlShown(chosen: nil))
        #expect(LayoutMode.phone.zoomControlShown(chosen: true))
        #expect(!LayoutMode.wide.zoomControlShown(chosen: false))
    }
}
