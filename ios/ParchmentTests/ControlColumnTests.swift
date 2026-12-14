import CoreGraphics
import Testing
@testable import Parchment

/// iPhone Duo's cover: the trailing safe-area column below the status region holds the map's controls.
struct ControlColumnTests {
    private let statusPill = CGRect(x: 382, y: 0, width: 84, height: 174)
    private let camera = CGRect(x: 399.7, y: 29.3, width: 37, height: 37)

    @Test func theColumnStartsBelowTheStatusRegion() {
        let column = ControlColumn.trailing(width: 382, trailingInset: 84, occlusions: [camera, statusPill])
        #expect(column == ControlColumn(width: 84, top: 174))
    }

    @Test func aPhoneWithoutASideColumnHasNone() {
        #expect(ControlColumn.trailing(width: 402, trailingInset: 0, occlusions: []) == nil)
    }

    @Test func aPhoneOnItsSideKeepsItsControlsWhereTheyAre() {
        #expect(ControlColumn.trailing(width: 750, trailingInset: 62, occlusions: []) == nil)
    }

    @Test func aRegionInsideTheContentIsNotTheColumns() {
        let island = CGRect(x: 140, y: 11, width: 125, height: 37)
        #expect(ControlColumn.trailing(width: 402, trailingInset: 84, occlusions: [island]) == nil)
    }

    @Test func aColumnTooNarrowForAControlIsIgnored() {
        #expect(ControlColumn.trailing(width: 420, trailingInset: 40, occlusions: [CGRect(x: 420, y: 0, width: 40, height: 100)]) == nil)
    }
}
