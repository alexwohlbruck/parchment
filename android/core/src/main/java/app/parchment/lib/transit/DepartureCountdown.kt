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
    val lineShape: BulletShape = BulletShape.Circle,
) {
    val endsAtMs: Long get() = departureMs + COUNTDOWN_LINGER_MS

    fun timeoutMs(nowMs: Long): Long = (endsAtMs - nowMs).coerceAtLeast(0)
}

/**
 * The countdown for a stop's next run, or null for a run without a time or one already gone. Its line is the board's
 * bullet: [curated] where Portolan knows the route, else the feed's own name.
 */
fun departureCountdown(
    route: TransitRoute,
    headsign: String,
    departure: TransitDeparture,
    stop: String,
    path: String?,
    nowMs: Long,
    t: Translate,
    curated: PortolanBullet? = null,
): DepartureCountdown? {
    val at = departureInstant(departure)?.toEpochMilli() ?: return null
    if (at + COUNTDOWN_LINGER_MS <= nowMs) return null
    val bullet = resolveRouteBullet(route, curated, t)
    return DepartureCountdown(
        stop = stop,
        line = bullet.label,
        lineColor = bullet.color,
        lineTextColor = bullet.textColor,
        headsign = headsign,
        routeType = route.type,
        departureMs = at,
        realtime = departure.realTime == true,
        path = path,
        lineShape = bullet.shape,
    )
}

/** The card's lines: the headsign under the line's bullet, the stop, and whether the time is live. */
data class CountdownText(val title: String, val text: String, val status: String)

/** With [bulletShown] false the icon is only the vehicle, so the title names the line: "New Haven · Stamford". */
fun countdownText(countdown: DepartureCountdown, nowMs: Long, t: Translate, bulletShown: Boolean = true): CountdownText = CountdownText(
    title = if (bulletShown) countdown.headsign else "${countdown.line} · ${countdown.headsign}",
    text = countdown.stop,
    status = when {
        nowMs >= countdown.departureMs -> t("platform.departure.departed")
        countdown.realtime -> t("platform.departure.live")
        else -> t("platform.departure.scheduled")
    },
)
