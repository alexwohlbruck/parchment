package app.parchment.lib.devices

// *The device's answer* steps 2–4: which fix answers a request, under the hourly budget and Battery Saver.

object RequestFix {
    const val FRESH_MS = 60_000L
    const val STILL_CACHE_MS = 5 * 60_000L
    const val SAVING_STILL_CACHE_MS = 15 * 60_000L
    const val STILL_ACCURACY_M = 100.0
    const val MAX_RESEND_AGE_MS = 30 * 60_000L
    const val MOVING_SPEED = 1.0
    const val PER_HOUR = 12
    const val HIGH_PER_HOUR = 4
    const val SAVING_PER_HOUR = 6
    private const val HOUR_MS = 3_600_000L

    enum class Accuracy { High, Balanced }

    sealed interface Decision {
        data object Cached : Decision

        data class Locate(val accuracy: Accuracy, val timeoutMs: Long) : Decision

        data object Nothing : Decision
    }

    data class Cached(val at: Long, val accuracy: Double?, val speed: Double?)

    data class Context(
        val now: Long,
        val cached: Cached?,
        /** Stationary for 3 min, or no 10 m move in 3 min. */
        val still: Boolean,
        /** Activity says walking, running, cycling or in a vehicle. */
        val activityMoving: Boolean,
        /** Battery Saver, or the app's own. */
        val saving: Boolean,
        val budget: Budget,
    )

    fun decide(c: Context): Decision {
        val age = c.cached?.let { c.now - it.at }
        if (age != null && age < FRESH_MS) return Decision.Cached
        val stillWindow = if (c.saving) SAVING_STILL_CACHE_MS else STILL_CACHE_MS
        val accuracy = c.cached?.accuracy
        if (c.still && age != null && age < stillWindow && accuracy != null && accuracy <= STILL_ACCURACY_M) return Decision.Cached
        val limit = if (c.saving) SAVING_PER_HOUR else PER_HOUR
        if (c.budget.count(c.now) >= limit) return if (age != null && age < MAX_RESEND_AGE_MS) Decision.Cached else Decision.Nothing
        val moving = c.activityMoving || (c.cached?.speed ?: 0.0) > MOVING_SPEED
        val high = moving && !c.saving && c.budget.highCount(c.now) < HIGH_PER_HOUR
        return if (high) Decision.Locate(Accuracy.High, 10_000) else Decision.Locate(Accuracy.Balanced, 8_000)
    }

    /** After a timeout: the best fix received, else the cache when it's under 30 min old. */
    fun fallback(best: Long?, cached: Long?, now: Long): Long? = best ?: cached?.takeIf { now - it < MAX_RESEND_AGE_MS }

    /** The new fixes requests took in the last hour. */
    data class Budget(val fixes: List<Long> = emptyList(), val high: List<Long> = emptyList()) {
        fun count(now: Long) = fixes.count { now - it < HOUR_MS }

        fun highCount(now: Long) = high.count { now - it < HOUR_MS }

        fun record(accuracy: Accuracy, now: Long) = Budget(
            fixes.filter { now - it < HOUR_MS } + now,
            high.filter { now - it < HOUR_MS } + if (accuracy == Accuracy.High) listOf(now) else emptyList(),
        )
    }
}
