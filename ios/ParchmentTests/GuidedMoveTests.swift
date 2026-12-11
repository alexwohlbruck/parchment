import Testing
@testable import Parchment

struct GuidedMoveTests {
    @Test func restsOnlyAfterTheLastJumpSettles() {
        var move = GuidedMove()
        #expect(move.restsIn(at: 10) == 0)
        move.jumped(at: 10)
        #expect(abs(move.restsIn(at: 10.1) - 0.15) < 1e-9)
        move.jumped(at: 10.2)
        #expect(abs(move.restsIn(at: 10.3) - 0.15) < 1e-9)
        #expect(move.restsIn(at: 10.5) == 0)
    }
}
