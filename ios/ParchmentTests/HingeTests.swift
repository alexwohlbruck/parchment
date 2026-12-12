import CoreGraphics
import Testing
@testable import Parchment

/// iPhone Duo's poses: the layout each picks, and the card kept clear of the fold.
struct HingeTests {
    private let inner = CGSize(width: 669, height: 917)
    private let across = CGRect(x: 0, y: 450, width: 669, height: 20)
    private let down = CGRect(x: 325, y: 0, width: 20, height: 917)

    @Test func halfOpenAcrossTheWindowIsTabletop() {
        let hinge = Hinge(pose: .partiallyOpen, division: across)
        #expect(hinge.isTabletop)
        #expect(LayoutMode(regularWidth: true, hinge: hinge) == .tabletop)
        #expect(LayoutMode(regularWidth: false, hinge: hinge) == .tabletop)
    }

    @Test(arguments: [Hinge.Pose.open, .closed])
    func flatOrClosedKeepsTheWindowsLayout(_ pose: Hinge.Pose) {
        let hinge = Hinge(pose: pose, division: across)
        #expect(LayoutMode(regularWidth: true, hinge: hinge) == .wide)
        #expect(LayoutMode(regularWidth: false, hinge: hinge) == .phone)
    }

    @Test func halfOpenWithoutAFoldInTheWindowIsNotTabletop() {
        #expect(!Hinge(pose: .partiallyOpen).isTabletop)
        #expect(!Hinge(pose: .partiallyOpen, division: down).isTabletop)
        #expect(LayoutMode(regularWidth: true, hinge: Hinge(pose: .partiallyOpen)) == .wide)
    }

    @Test func noHingeLeavesPhonesAndTabletsAlone() {
        #expect(LayoutMode(regularWidth: true, hinge: Hinge()) == .wide)
        #expect(LayoutMode(regularWidth: false, compactHeight: true, hinge: Hinge()) == .landscape)
        #expect(FloatingSheetMetrics.width(window: inner, layout: .wide, hinge: Hinge()) == FloatingSheetMetrics.compactWidth)
    }

    @Test func tabletopCardFillsTheWidthBelowTheFold() {
        let hinge = Hinge(pose: .partiallyOpen, division: across)
        #expect(FloatingSheetMetrics.width(window: inner, layout: .tabletop, hinge: hinge) == 669 - 24)
        #expect(FloatingSheetMetrics.tabletopHeight(window: inner, hinge: hinge) == 917 - 470 - 24)
        #expect(FloatingSheetMetrics.tabletopCover(window: inner, hinge: hinge, safeBottom: 20) == 917 - 450 + 20)
    }

    @Test func tabletopValuesAreNilOrZeroOtherwise() {
        let flat = Hinge(pose: .open, division: across)
        #expect(FloatingSheetMetrics.tabletopHeight(window: inner, hinge: flat) == nil)
        #expect(FloatingSheetMetrics.tabletopCover(window: inner, hinge: flat, safeBottom: 20) == 0)
    }

    @Test func theCardStopsShortOfAVerticalFold() {
        let narrow = CGRect(x: 300, y: 0, width: 20, height: 917)
        #expect(FloatingSheetMetrics.width(window: inner, layout: .wide, hinge: Hinge(pose: .open, division: narrow)) == 300 - 24)
        #expect(FloatingSheetMetrics.width(window: inner, layout: .wide, hinge: Hinge(pose: .open, division: down)) == FloatingSheetMetrics.compactWidth)
    }

    @Test func theCardNeverGoesBelowTheMinimumWidth() {
        let early = CGRect(x: 150, y: 0, width: 20, height: 917)
        #expect(FloatingSheetMetrics.width(window: inner, layout: .wide, hinge: Hinge(division: early)) == CompactWidth.minimum)
    }
}
