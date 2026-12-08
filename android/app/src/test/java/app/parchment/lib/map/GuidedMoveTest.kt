package app.parchment.lib.map

import org.junit.Assert.assertEquals
import org.junit.Test

class GuidedMoveTest {
    @Test fun restsAtOnceWithoutJumps() {
        assertEquals(0L, GuidedMove().restsIn(1_000))
    }

    @Test fun holdsTheRestBetweenFrameJumps() {
        val move = GuidedMove(settleMs = 250)
        move.jumped(1_000)
        assertEquals(234L, move.restsIn(1_016))
        move.jumped(1_016)
        assertEquals(250L, move.restsIn(1_016))
    }

    @Test fun restsOnceTheJumpsStop() {
        val move = GuidedMove(settleMs = 250)
        move.jumped(1_000)
        assertEquals(0L, move.restsIn(1_250))
    }
}
