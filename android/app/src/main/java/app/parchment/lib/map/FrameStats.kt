package app.parchment.lib.map

import java.util.Locale

/** Gathers the engine's per-frame GPU stats into one line a second: the median and worst frame, each pass's, and VAOs made. */
class FrameStatsWindow(private val windowMs: Long = 1_000) {
    private val frameMs = ArrayList<Double>()
    private val passMs = ArrayList<DoubleArray>()
    private var vertexArrays = 0L
    private var mostVertexArrays = 0L
    private var vertexArraysTotal = -1L
    private var startedAt = -1L

    /**
     * Adds a frame finished at [nowMs]; returns the summary once [windowMs] have passed since the window's first frame.
     * [vertexArraysCreatedTotal] is the engine's running total since the map started, so each frame counts its increase.
     */
    fun add(nowMs: Long, gpuFrameMs: Double, gpuPassMs: DoubleArray?, vertexArraysCreatedTotal: Long): String? {
        if (startedAt < 0) startedAt = nowMs
        frameMs += gpuFrameMs
        passMs += gpuPassMs?.copyOf() ?: DoubleArray(0)
        val created = when {
            vertexArraysTotal < 0 -> 0
            vertexArraysCreatedTotal < vertexArraysTotal -> vertexArraysCreatedTotal
            else -> vertexArraysCreatedTotal - vertexArraysTotal
        }
        vertexArraysTotal = vertexArraysCreatedTotal
        vertexArrays += created
        mostVertexArrays = maxOf(mostVertexArrays, created)
        if (nowMs - startedAt < windowMs) return null
        val passes = (0 until (passMs.maxOfOrNull { it.size } ?: 0)).map { i -> passMs.mapNotNull { it.getOrNull(i) } }
        val line = String.format(
            Locale.ROOT,
            "frames=%d gpuFrameMs p50=%.2f max=%.2f gpuPassMs p50=[%s] max=[%s] vertexArraysCreated sum=%d max=%d",
            frameMs.size, median(frameMs), frameMs.max(),
            passes.joinToString(",") { "%.2f".format(Locale.ROOT, median(it)) },
            passes.joinToString(",") { "%.2f".format(Locale.ROOT, it.max()) },
            vertexArrays, mostVertexArrays,
        )
        frameMs.clear()
        passMs.clear()
        vertexArrays = 0
        mostVertexArrays = 0
        startedAt = -1
        return line
    }

    private fun median(values: List<Double>) = values.sorted()[values.size / 2]
}

/** Counts GeoJSON source updates by source id into one line a second, busiest first. */
class SourceUpdateWindow(private val windowMs: Long = 1_000) {
    private val counts = HashMap<String, Int>()
    private var startedAt = -1L

    /** Records an update to [id] at [nowMs]; returns the summary once [windowMs] have passed since the window's first update. */
    fun add(nowMs: Long, id: String): String? {
        if (startedAt < 0) startedAt = nowMs
        counts[id] = (counts[id] ?: 0) + 1
        if (nowMs - startedAt < windowMs) return null
        val line = "sources " + counts.entries.sortedByDescending { it.value }.joinToString(" ") { "${it.key}=${it.value}" }
        counts.clear()
        startedAt = -1
        return line
    }
}
