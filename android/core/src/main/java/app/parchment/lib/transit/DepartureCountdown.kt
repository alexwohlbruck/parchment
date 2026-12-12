package app.parchment.lib.transit

import app.parchment.lib.i18n.Translate
import app.parchment.types.TransitDeparture
import app.parchment.types.TransitRoute

/** A countdown stays this long past its departure, then removes itself. */
const val COUNTDOWN_LINGER_MS = 2 * 60_000L

/** One departure counted down on the lock screen (23b, 23c): what the card shows and when it leaves. */
data class DepartureCountdown(
    val stop: String,
    val line: String,
    val lineColor: String?,
    val lineTextColor: String?,
    val headsign: String,
    val routeType: Int?,
    val departureMs: Long,
    val realtime: Boolean,
    /** The stop's place path, which a tap opens. */
    val path: String?,
) {
    val endsAtMs: Long get() = departureMs + COUNTDOWN_LINGER_MS

    fun timeoutMs(nowMs: Long): Long = (endsAtMs - nowMs).coerceAtLeast(0)
}

/** The countdown for a stop's next run, or null for a run without a time or one already gone. */
fun departureCountdown(
    route: TransitRoute,
    headsign: String,
    departure: TransitDeparture,
    stop: String,
    path: String?,
    nowMs: Long,
    t: Translate,
): DepartureCountdown? {
    val at = departureInstant(departure)?.toEpochMilli() ?: return null
    if (at + COUNTDOWN_LINGER_MS <= nowMs) return null
    return DepartureCountdown(
        stop = stop,
        line = getRouteBulletLabel(route.shortName, route.longName, route.type, t),
        lineColor = route.color,
        lineTextColor = route.textColor,
        headsign = headsign,
        routeType = route.type,
        departureMs = at,
        realtime = departure.realTime == true,
        path = path,
    )
}

/** The card's lines: the headsign under the line's bullet, the stop, and whether the time is live. */
data class CountdownText(val title: String, val text: String, val status: String)

fun countdownText(countdown: DepartureCountdown, nowMs: Long, t: Translate): CountdownText = CountdownText(
    title = countdown.headsign,
    text = countdown.stop,
    status = when {
        nowMs >= countdown.departureMs -> t("platform.departure.departed")
        countdown.realtime -> t("platform.departure.live")
        else -> t("platform.departure.scheduled")
    },
)
