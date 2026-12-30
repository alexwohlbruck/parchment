package app.parchment.lib.transit.portolan

import app.parchment.lib.transit.PortolanIndexEntry
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// The web's lib/transit/portolan/mounts.ts and lib/transit/portolan-merged.ts.

data class Viewport(val w: Double, val s: Double, val e: Double, val n: Double)

/** A merged pyramid: city systems in `_local`, cross-border rail in `_intercity`. */
data class MergedTier(
    val tier: String,
    val feeds: List<String>,
    val maxzoom: Int,
    val bounds: List<Double>?,
    val version: String?,
)

val MERGED_TIERS = listOf("_local", "_intercity")

/** Feeds wanted for one viewport. Midtown Manhattan alone touches 17. */
const val MAX_MOUNTED = 24

/** Feeds kept mounted in total, counting the ones the viewport has left. */
const val MAX_KEPT = 40

private const val MOUNT_PAD = 0.25

private fun Viewport.padded(pad: Double): Viewport {
    val width = e - w
    val height = n - s
    return Viewport(w - width * pad, s - height * pad, e + width * pad, n + height * pad)
}

private fun hits(box: List<Double>?, v: Viewport) =
    box == null || box.size != 4 || (box[0] <= v.e && box[2] >= v.w && box[1] <= v.n && box[3] >= v.s)

private fun distance(box: List<Double>?, v: Viewport): Double {
    if (box == null || box.size != 4) return 0.0
    val cx = (v.w + v.e) / 2
    val cy = (v.s + v.n) / 2
    val dx = maxOf(box[0] - cx, 0.0, cx - box[2])
    val dy = maxOf(box[1] - cy, 0.0, cy - box[3])
    return dx * dx + dy * dy
}

data class MountPlan(val want: List<PortolanIndexEntry>, val drop: List<String>)

/** `planMounts`: the nearest feeds the padded viewport touches, and the farthest spares past [MAX_KEPT]. */
fun planMounts(regions: List<PortolanIndexEntry>, view: Viewport, mounted: Set<String>): MountPlan {
    val near = view.padded(MOUNT_PAD)
    val want = regions.filter { hits(it.bounds, near) }.sortedBy { distance(it.bounds, view) }.take(MAX_MOUNTED)
    val wanted = want.map { it.feed }.toSet()
    val byFeed = regions.associateBy { it.feed }
    val spare = mounted.filter { it !in wanted }
        .map { feed -> feed to (byFeed[feed]?.let { distance(it.bounds, view) } ?: Double.POSITIVE_INFINITY) }
        .sortedByDescending { it.second }
    val fresh = want.count { it.feed !in mounted }
    val excess = maxOf(0, mounted.size + fresh - MAX_KEPT)
    val drop = spare.filterIndexed { i, (_, d) -> i < excess || d == Double.POSITIVE_INFINITY }.map { it.first }
    return MountPlan(want, drop)
}

/** `perFeedRegions`: the feeds still needing a pyramid of their own. */
fun perFeedRegions(regions: List<PortolanIndexEntry>, merged: List<MergedTier>): List<PortolanIndexEntry> {
    val inMerged = merged.flatMap { it.feeds }.toSet()
    return regions.filter { it.feed !in inMerged }
}

/** A pyramid's tile template with Barrelman's elevation format; merged tiers carry their version. */
fun pyramidTiles(proxyBase: String, feed: String, version: String? = null): String {
    val base = "$proxyBase/${java.net.URLEncoder.encode(feed, Charsets.UTF_8.name()).replace("+", "%20")}/{z}/{x}/{y}.mvt"
    val versioned = version?.let { "$base?v=${java.net.URLEncoder.encode(it, Charsets.UTF_8.name())}" } ?: base
    return "$versioned${if ('?' in versioned) '&' else '?'}elevation=$ELEVATION_FORMAT"
}

/** `ELEVATION_FORMAT` of the web's lib/map-elevation/elevated-lines.ts. */
const val ELEVATION_FORMAT = 7

/** `parseMergedTileJSON`: a manifest the client can draw from, or null for anything malformed. */
fun parseMergedTier(tier: String, json: JsonObject): MergedTier? {
    val feeds = (json["feeds"] as? JsonArray)
        ?.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString && p.content.isNotEmpty() }?.content }
        .orEmpty()
    if (feeds.isEmpty()) return null
    val maxzoom = (json["maxzoom"] as? JsonPrimitive)?.content?.toDoubleOrNull()?.toInt() ?: 15
    val bounds = (json["bounds"] as? JsonArray)?.mapNotNull { it.toString().toDoubleOrNull() }?.takeIf { it.size == 4 }
    val version = (json["version"] as? JsonPrimitive)?.takeIf { it.isString && it.content.isNotEmpty() }?.content
    return MergedTier(tier, feeds, maxzoom, bounds, version)
}
