package app.parchment.lib.map

import java.util.Locale

/** Gathers the engine's per-frame GPU/CPU stats into one line a second: fps, frame dt spikes, CPU, GPU passes, draws, VAOs. */
class FrameStatsWindow(private val windowMs: Long = 1_000) {
    private val frameMs = ArrayList<Double>()
    private val cpuMs = ArrayList<Double>()
    private val dtMs = ArrayList<Double>()
    private val draws = ArrayList<Int>()
    private val passMs = ArrayList<DoubleArray>()
    private var vertexArrays = 0L
    private var mostVertexArrays = 0L
    private var vertexArraysTotal = -1L
    private var startedAt = -1L
    private var lastFrameNs = -1L

    fun add(
        nowMs: Long,
        gpuFrameMs: Double,
        gpuPassMs: DoubleArray?,
        vertexArraysCreatedTotal: Long,
        cpuFrameMs: Double = -1.0,
        drawCalls: Int = 0,
        nowNs: Long = 0L,
    ): String? {
        if (startedAt < 0) startedAt = nowMs
        if (nowNs > 0L) {
            if (lastFrameNs > 0L) dtMs += (nowNs - lastFrameNs) / 1_000_000.0
            lastFrameNs = nowNs
        }
        if (gpuFrameMs >= 0.0) frameMs += gpuFrameMs
        if (cpuFrameMs >= 0.0) cpuMs += cpuFrameMs
        draws += drawCalls
        if (gpuPassMs != null && gpuPassMs.any { it >= 0.0 }) passMs += gpuPassMs.copyOf()
        val created = when {
            vertexArraysTotal < 0 -> 0
            vertexArraysCreatedTotal < vertexArraysTotal -> vertexArraysCreatedTotal
            else -> vertexArraysCreatedTotal - vertexArraysTotal
        }
        vertexArraysTotal = vertexArraysCreatedTotal
        vertexArrays += created
        mostVertexArrays = maxOf(mostVertexArrays, created)
        if (nowMs - startedAt < windowMs) return null
        val passes = (0 until (passMs.maxOfOrNull { it.size } ?: 0)).map { i -> passMs.mapNotNull { it.getOrNull(i)?.takeIf { v -> v >= 0.0 } } }
        val line = String.format(
            Locale.ROOT,
            "frames=%d dtMs p50=%.1f p95=%.1f max=%.1f cpuMs p50=%.1f max=%.1f gpuFrameMs p50=%.2f max=%.2f gpuPassMs p50=[%s] draws=%d/%d vertexArraysCreated sum=%d max=%d",
            draws.size,
            percentile(dtMs, 0.50), percentile(dtMs, 0.95), dtMs.maxOrNull() ?: -1.0,
            percentile(cpuMs, 0.50), cpuMs.maxOrNull() ?: -1.0,
            percentile(frameMs, 0.50), frameMs.maxOrNull() ?: -1.0,
            passes.joinToString(",") { "%.2f".format(Locale.ROOT, percentile(it, 0.50)) },
            draws.sorted()[draws.size / 2], draws.maxOrNull() ?: 0,
            vertexArrays, mostVertexArrays,
        )
        frameMs.clear()
        cpuMs.clear()
        dtMs.clear()
        draws.clear()
        passMs.clear()
        vertexArrays = 0
        mostVertexArrays = 0
        startedAt = -1
        return line
    }

    private fun percentile(values: List<Double>, q: Double): Double {
        if (values.isEmpty()) return -1.0
        val sorted = values.sorted()
        return sorted[((sorted.size - 1) * q).toInt().coerceIn(0, sorted.lastIndex)]
    }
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
