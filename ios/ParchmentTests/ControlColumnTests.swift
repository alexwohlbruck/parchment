import CoreGraphics
import Testing
@testable import Parchment

/// iPhone Duo's cover: the trailing safe-area column below the status region holds the map's controls.
struct ControlColumnTests {
    private let statusPill = CGRect(x: 382, y: 0, width: 84, height: 174)
    private let camera = CGRect(x: 399.7, y: 29.3, width: 37, height: 37)
    private let cover = CGSize(width: 382, height: 644)

    @Test func theColumnStartsBelowTheStatusRegion() {
        let column = ControlColumn.trailing(size: cover, trailingInset: 84, occlusions: [camera, statusPill])
        #expect(column == ControlColumn(width: 84, top: 174))
    }

    @Test func aPhoneWithoutASideColumnHasNone() {
        #expect(ControlColumn.trailing(size: CGSize(width: 402, height: 800), trailingInset: 0, occlusions: []) == nil)
    }

    @Test func aPhoneOnItsSideKeepsItsControlsWhereTheyAre() {
        #expect(ControlColumn.trailing(size: CGSize(width: 750, height: 350), trailingInset: 62, occlusions: []) == nil)
    }

    @Test func aRegionInsideTheContentIsNotTheColumns() {
        let island = CGRect(x: 140, y: 11, width: 125, height: 37)
        #expect(ControlColumn.trailing(size: CGSize(width: 402, height: 800), trailingInset: 84, occlusions: [island]) == nil)
    }

    @Test func aColumnTooNarrowForAControlIsIgnored() {
        #expect(ControlColumn.trailing(size: CGSize(width: 420, height: 800), trailingInset: 40, occlusions: [CGRect(x: 420, y: 0, width: 40, height: 100)]) == nil)
    }

    @Test func onItsSideWithTheStatusRegionBelowTheColumnEndsAboveIt() {
        let sideways = CGSize(width: 594, height: 432)
        let region = CGRect(x: 594, y: 384, width: 84, height: 82)
        let camera = CGRect(x: 611.7, y: 399.7, width: 37, height: 37)
        #expect(ControlColumn.trailing(size: sideways, trailingInset: 84, occlusions: [camera, region])
            == ControlColumn(width: 84, top: 0, bottom: 48))
    }
}
