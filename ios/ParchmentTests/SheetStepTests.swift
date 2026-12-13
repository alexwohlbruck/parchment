import Testing
@testable import Parchment

/// A sheet takes a drag from its list: lifting grows it to its tallest detent, pulling down from the top steps one down.
struct SheetStepTests {
    @Test(arguments: [0, 1])
    func liftingGoesStraightToTheTallest(_ index: Int) {
        #expect(SheetStep.next(index: index, count: 3, expanding: true) == 2)
    }

    @Test func pullingDownStepsOneDetent() {
        #expect(SheetStep.next(index: 2, count: 3, expanding: false) == 1)
        #expect(SheetStep.next(index: 1, count: 3, expanding: false) == 0)
    }

    @Test func theShortestStaysPut() {
        #expect(SheetStep.next(index: 0, count: 3, expanding: false) == 0)
        #expect(SheetStep.next(index: 0, count: 0, expanding: true) == 0)
    }
}
