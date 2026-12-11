package app.parchment.lib.map

/**
 * Guidance places the camera with a jump every frame, and the engine reports each jump as a move that came to rest.
 * This treats the jumps as one move, which rests [settleMs] after the last of them.
 */
class GuidedMove(private val settleMs: Long = 250) {
    private var lastJumpMs: Long? = null

    fun jumped(nowMs: Long) {
        lastJumpMs = nowMs
    }

    /** Milliseconds from [nowMs] until the move may rest; 0 once no jump is recent. */
    fun restsIn(nowMs: Long): Long = lastJumpMs?.let { (it + settleMs - nowMs).coerceAtLeast(0) } ?: 0
}
