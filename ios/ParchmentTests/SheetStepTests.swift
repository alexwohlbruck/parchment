import CoreGraphics
import Testing
@testable import Parchment

/// A sheet takes a drag from its list a detent at a time, as the web's peek, mid and full snap points.
struct SheetStepTests {
    @Test func liftingStepsOneDetentUp() {
        #expect(SheetStep.next(index: 0, count: 3, expanding: true) == 1)
        #expect(SheetStep.next(index: 1, count: 3, expanding: true) == 2)
        #expect(SheetStep.next(index: 2, count: 3, expanding: true) == 2)
    }

    @Test func pullingDownStepsOneDetentDown() {
        #expect(SheetStep.next(index: 2, count: 3, expanding: false) == 1)
        #expect(SheetStep.next(index: 1, count: 3, expanding: false) == 0)
        #expect(SheetStep.next(index: 0, count: 3, expanding: false) == 0)
    }

    @Test func onlyAFastUpwardReleaseIsAFlick() {
        #expect(SheetStep.isFlick(-1500))
        #expect(!SheetStep.isFlick(-400))
        #expect(!SheetStep.isFlick(1500))
    }

    @Test func noDetentsStayPut() {
        #expect(SheetStep.next(index: 0, count: 0, expanding: true) == 0)
    }
}
