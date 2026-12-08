package app.parchment.lib.offline

import app.parchment.types.OfflinePart
import app.parchment.types.OfflineRegionStatus
import kotlin.math.floor

/** How an area's packs and packages add up to its progress and status (21b *Progress*, *Statuses*). */
object OfflineProgress {
    /** A pack the engine reports errors for counts as failed once it saves nothing for this long while online. */
    const val FAIL_AFTER_MS = 120_000L

    /** [precise]: the engine's count is final rather than a running lower bound. */
    data class Pack(
        val part: OfflinePart,
        val completed: Long,
        val expected: Long,
        val precise: Boolean,
        val bytes: Long,
        val complete: Boolean,
        val failed: Boolean = false,
    )

    sealed interface Package {
        data object Pending : Package
        data class Saved(val bytes: Long) : Package
        data object Failed : Package
    }

    /** [hasFailed]: every part has stopped and at least one failed. */
    data class Summary(val saved: Int, val failed: Int, val bytes: Long, val percent: Int, val complete: Boolean, val hasFailed: Boolean)

    /** [planned] is the plan's count per part, the baseline until the engine knows its own. */
    fun summarize(packs: List<Pack>, planned: Map<OfflinePart, Int>, packages: List<Package>): Summary {
        var saved = 0L
        var bytes = 0L
        var expected = 0L
        var failedResources = 0
        for (pack in packs) {
            saved += pack.completed
            bytes += pack.bytes
            expected += if (pack.precise) pack.expected else maxOf(pack.expected, (planned[pack.part] ?: 0).toLong())
        }
        for (pkg in packages) {
            expected += 1
            when (pkg) {
                is Package.Saved -> {
                    saved += 1
                    bytes += pkg.bytes
                }
                Package.Failed -> failedResources += 1
                Package.Pending -> Unit
            }
        }
        val complete = packs.all { it.complete } && packages.all { it is Package.Saved }
        val failedParts = packs.count { it.failed } + packages.count { it == Package.Failed }
        val stopped = packs.all { it.complete || it.failed } && Package.Pending !in packages
        val raw = if (expected > 0) floor(100.0 * (saved + failedResources) / expected).toInt() else 0
        return Summary(saved.toInt(), failedParts, bytes, if (complete) 100 else minOf(raw, 99), complete, stopped && failedParts > 0)
    }

    /** The failed rule: an error the engine reported, then no progress for [FAIL_AFTER_MS] while online. */
    fun isFailed(lastError: Long?, lastProgress: Long, now: Long, online: Boolean): Boolean {
        if (!online || lastError == null || lastError <= lastProgress) return false
        return now - lastProgress >= FAIL_AFTER_MS
    }

    fun status(summary: Summary, paused: Boolean): OfflineRegionStatus = when {
        summary.complete -> OfflineRegionStatus.Ready
        paused -> OfflineRegionStatus.Paused
        summary.hasFailed -> OfflineRegionStatus.Failed
        else -> OfflineRegionStatus.Downloading
    }
}
