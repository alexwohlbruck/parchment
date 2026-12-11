import CoreGraphics
import Testing
@testable import Parchment

/// 24d's screen matrix: the row a window falls in, from its size alone.
struct ScreenMatrixTests {
    @Test(arguments: [CGSize(width: 667, height: 375), CGSize(width: 844, height: 390), CGSize(width: 956, height: 440)])
    func aPhoneOnItsSideIsCompactHeight(_ window: CGSize) {
        #expect(LayoutMode.isCompactHeight(window))
        #expect(LayoutMode(regularWidth: window.width > 900, compactHeight: true) == .landscape)
    }

    @Test(arguments: [CGSize(width: 375, height: 667), CGSize(width: 320, height: 568), CGSize(width: 1024, height: 768), CGSize(width: 320, height: 400)])
    func portraitPhonesAndTabletsAreNot(_ window: CGSize) {
        #expect(!LayoutMode.isCompactHeight(window))
    }

    @Test func onlyThePhoneLayoutUsesSheets() {
        #expect(!LayoutMode.phone.usesCard)
        #expect(LayoutMode.landscape.usesCard)
        #expect(LayoutMode.wide.usesCard)
        #expect(LayoutMode(regularWidth: true) == .wide)
        #expect(LayoutMode(regularWidth: false) == .phone)
    }

    @Test func zoomStaysOffOnPhonesOnTheirSideAndInNarrowWindows() {
        #expect(!LayoutMode.landscape.zoomControlShown(chosen: nil))
        #expect(LayoutMode.landscape.zoomControlShown(chosen: true))
        #expect(!LayoutMode.wide.zoomControlShown(chosen: true, narrow: true))
    }

    @Test func narrowBelow340WithTilesInOneColumn() {
        #expect(CompactWidth.isNarrow(320))
        #expect(CompactWidth.isNarrow(CompactWidth.minimum))
        #expect(!CompactWidth.isNarrow(375))
        #expect(!CompactWidth.isNarrow(0))
        #expect(CompactWidth.tileColumns(narrow: true, accessibilitySize: false) == 1)
        #expect(CompactWidth.tileColumns(narrow: false, accessibilitySize: true) == 1)
        #expect(CompactWidth.tileColumns(narrow: false, accessibilitySize: false) == 2)
    }

    @Test func aNarrowWindowShowsTheCompassOnlyWhileTurned() {
        #expect(CompactWidth.compassVisibility(.always, narrow: true) == .whileRotating)
        #expect(CompactWidth.compassVisibility(.always, narrow: false) == .always)
        #expect(CompactWidth.compassVisibility(.never, narrow: true) == .never)
    }

    @Test func theLandscapeCardLeavesHalfTheWindowToTheMap() {
        #expect(FloatingSheetMetrics.width(window: CGSize(width: 667, height: 375), layout: .landscape) == 320)
        #expect(FloatingSheetMetrics.width(window: CGSize(width: 568, height: 320), layout: .landscape) == 280)
        #expect(FloatingSheetMetrics.width(window: CGSize(width: 1376, height: 1032), layout: .wide) == 375)
    }
}
