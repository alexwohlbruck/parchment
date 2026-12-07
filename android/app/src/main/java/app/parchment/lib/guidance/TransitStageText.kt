package app.parchment.lib.guidance

import app.parchment.lib.i18n.Translate
import app.parchment.lib.time.formatDurationCompact

// From the web's lib/guidance/transit-stage-text.ts.

private const val DEPARTING_NOW_SEC = 30

/** "Departs in 4m", or "Departing now" in its last half minute. */
fun departureText(departureMs: Double, nowMs: Double, t: Translate): String {
    val sec = (departureMs - nowMs) / 1000
    return if (sec < DEPARTING_NOW_SEC) t("guidance.transit.departingNow") else t("guidance.transit.departsIn", mapOf("duration" to formatDurationCompact(sec)))
}

/** When to get off, as the ride's headline. */
fun alightText(stage: TransitStage.Riding, t: Translate): String = when {
    stage.alighting -> t("guidance.transit.getOffNow")
    stage.stopsLeft == 1 -> t("guidance.transit.getOffNext")
    else -> t("guidance.transit.getOffAt", mapOf("stop" to stage.alight))
}

/** The line a waiting or riding stage leads with, or null for a stage that needs the full card. */
fun stageHeadline(stage: TransitStage, nowMs: Double, t: Translate): String? = when (stage) {
    is TransitStage.Wait -> departureText(stage.departureMs, nowMs, t)
    is TransitStage.Riding -> alightText(stage, t)
    else -> null
}
