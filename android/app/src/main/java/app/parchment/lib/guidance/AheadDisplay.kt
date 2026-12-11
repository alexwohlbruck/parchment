package app.parchment.lib.guidance

import app.parchment.lib.i18n.Translate
import app.parchment.lib.time.formatDurationCompact

// What a place found along the route reads as (`AheadSearch.vue`'s `distance` and `detour`).

private const val ON_THE_WAY_SECONDS = 60

/** "350 m ahead · +2m", or "· On the way" for a detour under a minute; no detour part when it couldn't be routed. */
fun aheadDetail(alongDistance: Double, detourSeconds: Double?, metric: Boolean, t: Translate): String {
    val distance = bannerDistance(alongDistance, metric)
    val ahead = t("guidance.ahead.ahead", mapOf("distance" to "${distance.value} ${t("guidance.units.${distance.unit.id}")}"))
    val detour = detourSeconds?.let {
        if (it < ON_THE_WAY_SECONDS) t("guidance.ahead.onTheWay") else t("guidance.ahead.detour", mapOf("duration" to formatDurationCompact(it)))
    }
    return listOfNotNull(ahead, detour).joinToString(" · ")
}
