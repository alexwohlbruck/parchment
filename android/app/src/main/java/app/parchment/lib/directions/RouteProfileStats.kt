package app.parchment.lib.directions

import app.parchment.lib.i18n.Translate
import kotlin.math.roundToInt

// The web's lib/directions/route-profile-stats.ts: the legend under a coloured trip.

data class ProfileStat(val key: String, val labelKey: String, val color: String, val percentage: Int)

/** Share of distance in each of a profile's categories, largest first. */
fun profileStats(edges: List<RouteEdgeSegment>, profile: RouteProfileType): List<ProfileStat> {
    data class Total(var distance: Double, val labelKey: String, val color: String)
    val totals = linkedMapOf<String, Total>()
    var total = 0.0
    for (edge in edges) {
        val category = getEdgeCategory(profile, edge)
        val distance = edge.endDistance - edge.startDistance
        total += distance
        totals.getOrPut(category.group) { Total(0.0, category.labelKey, category.color) }.distance += distance
    }
    if (total == 0.0) return emptyList()
    return totals.map { (group, g) -> ProfileStat(group, g.labelKey, g.color, jsRound(g.distance / total * 100)) }
        .filter { it.percentage > 0 }
        .sortedByDescending { it.percentage }
}

private fun jsRound(value: Double) = kotlin.math.floor(value + 0.5).roundToInt()

/** One line for a profile's stats: its main category, or that it's mixed. */
fun profileSummary(stats: List<ProfileStat>, profile: RouteProfileType, t: Translate): String {
    if (stats.isEmpty()) return ""
    val top = stats[0]
    val next = stats.getOrNull(1)
    fun label(stat: ProfileStat) = t(stat.labelKey)
    return when {
        top.percentage >= 90 -> label(top)
        top.percentage >= 65 -> t("directions.colorBy.mostly", mapOf("label" to label(top).lowercase()))
        stats.size == 2 && next != null && next.percentage >= 25 ->
            t("directions.colorBy.pair", mapOf("first" to label(top), "second" to label(next).lowercase()))
        else -> t("directions.colorBy.mixed.${profile.id}")
    }
}
