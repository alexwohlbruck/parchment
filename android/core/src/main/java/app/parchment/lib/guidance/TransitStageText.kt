package app.parchment.lib.guidance

import app.parchment.lib.i18n.Translate
import app.parchment.lib.directions.Race
import app.parchment.lib.time.formatDurationCompact
import app.parchment.lib.time.formatDurationLong
import app.parchment.lib.time.formatDurationShort
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max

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

/** Seconds under a minute, else minutes and hours, in the rider's units. */
fun rideDuration(seconds: Double, t: Translate): String =
    if (seconds < 60) formatDurationShort(seconds, t("directions.duration.minutes"), t("directions.duration.seconds"))
    else formatDurationLong(seconds, t("directions.duration.hoursLong"), t("directions.duration.minutes"))

private val TRAVEL_KEYS = mapOf("walking" to "walk", "cycling" to "cycle", "biking" to "cycle", "driving" to "drive")

/** What follows getting off, as one line; a change of line is drawn with its bullet instead, so it has none. */
fun afterRideText(after: AfterRide, t: Translate): String? {
    fun place(to: String?) = to?.let { " " + t("guidance.transit.toPlace", mapOf("place" to it)) }.orEmpty()
    return when (after) {
        is AfterRide.Walk -> t("guidance.transit.after.walk", mapOf("duration" to rideDuration(after.seconds, t))) + place(after.to)
        is AfterRide.Travel -> t("guidance.transit.after.${TRAVEL_KEYS[after.mode] ?: "travel"}", mapOf("duration" to rideDuration(after.seconds, t))) + place(after.to)
        is AfterRide.Arrive -> after.to?.let { t("guidance.transit.after.arriveAt", mapOf("place" to it)) } ?: t("guidance.transit.after.arrive")
        is AfterRide.Transfer -> null
    }
}

/** How reaching the stop meets the departure: the minutes to spare, or how late. */
fun raceSpareText(race: Race, t: Translate): String {
    val spare = race.spareMs / 60_000
    return when {
        race.spareMs < 0 -> t("directions.advice.status.short", mapOf("minutes" to max(1, ceil(-spare).toInt()).toString()))
        spare < 1 -> t("directions.advice.status.spareNone")
        else -> t("directions.advice.status.spare", mapOf("minutes" to floor(spare).toInt().toString()))
    }
}

/** The stage as the lock-screen notification puts it: what to do, then where or how many stops are left. */
fun stageNotice(stage: TransitStage, line: String?, nowMs: Double, t: Translate): Pair<String, String?> = when (stage) {
    is TransitStage.ToStop -> departureText(stage.departureMs, nowMs, t) to stage.stop
    is TransitStage.Wait -> departureText(stage.departureMs, nowMs, t) to t("guidance.transit.from", mapOf("stop" to stage.stop))
    is TransitStage.Riding -> alightText(stage, t) to
        if (stage.alighting) stage.alight else t.plural("guidance.transit.stopsLeft", stage.stopsLeft, mapOf("n" to stage.stopsLeft.toString()))
    is TransitStage.MissedVehicle -> t("guidance.transit.missedVehicle", mapOf("line" to line.orEmpty())).trim() to null
    is TransitStage.MissedStop -> t("guidance.transit.missedStop", mapOf("stop" to stage.alight)) to t("guidance.transit.missedStopHint")
}
