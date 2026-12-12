package app.parchment.lib.directions

import app.parchment.lib.color.PaletteHue
import app.parchment.lib.i18n.Translate
import app.parchment.lib.transit.routeHex
import app.parchment.types.CurrencyAmount
import java.text.NumberFormat
import java.time.Instant
import java.time.ZoneId
import java.util.Currency
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.max

// From the web's lib/directions/trip-display.ts. Clock times follow the locale and the device's 24-hour setting.

fun clockFormatter(use24Hour: Boolean, locale: Locale = Locale.getDefault()): DateTimeFormatter =
    DateTimeFormatter.ofPattern(if (use24Hour) "HH:mm" else "h:mm a", locale)

/** "3:48 PM", or "15:48". */
fun formatClock(time: Instant, use24Hour: Boolean, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String =
    clockFormatter(use24Hour, locale).format(time.atZone(zone))

/** The clock without its AM/PM marker, which the row around it implies. */
fun formatClockCompact(time: Instant, use24Hour: Boolean, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String =
    DateTimeFormatter.ofPattern(if (use24Hour) "HH:mm" else "h:mm", locale).format(time.atZone(zone))

/** "3:30 – 3:48 PM": the start drops its marker only when both ends share it. */
fun formatTimeRange(start: Instant, end: Instant, use24Hour: Boolean, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String {
    val samePeriod = (start.atZone(zone).hour < 12) == (end.atZone(zone).hour < 12)
    val from = if (samePeriod || use24Hour) formatClockCompact(start, use24Hour, zone, locale) else formatClock(start, use24Hour, zone, locale)
    return "$from – ${formatClock(end, use24Hour, zone, locale)}"
}

/** A segment's duration without the wait folded into it. */
fun movingDuration(duration: Double?, waitSeconds: Double?): Double = max(0.0, (duration ?: 0.0) - (waitSeconds ?: 0.0))

/** Suggestions in the planner's ranking, best first. */
fun <T> byRank(trips: List<T>, rank: (T) -> Int): List<T> = trips.sortedBy(rank)

/** An amount in its own currency and the device's locale. */
fun formatCost(cost: CurrencyAmount, locale: Locale = Locale.getDefault()): String = NumberFormat.getCurrencyInstance(locale).apply {
    runCatching { currency = Currency.getInstance(cost.currency) }
}.format(cost.amount)

/** "≈ $12.12": the estimated single-ride fare. */
fun formatRentalFare(pricing: RentalPricing, t: Translate): String =
    t("directions.fare.estimate", mapOf("price" to formatCost(CurrencyAmount(pricing.estimatedCost, pricing.currency))))

/** "$4.99 unlock + $0.41/min": the rate card behind the estimate. */
fun formatFareBreakdown(pricing: RentalPricing, t: Translate): String {
    val unlock = t("directions.fare.unlock", mapOf("price" to formatCost(CurrencyAmount(pricing.unlockPrice, pricing.currency))))
    if (pricing.perMinuteRate <= 0) return unlock
    return t("directions.fare.perMinute", mapOf("unlock" to unlock, "price" to formatCost(CurrencyAmount(pricing.perMinuteRate, pricing.currency))))
}

/** Waits under a minute are timetable noise rather than something to show. */
fun waitMinutes(waitSeconds: Double?): Int {
    val wait = waitSeconds ?: 0.0
    return if (wait >= 60) kotlin.math.floor(wait / 60 + 0.5).toInt() else 0
}

data class RideDirection(val label: String?, val toward: String?)

/** The direction as signed ("Uptown & The Bronx") with its terminal second, else the headsign alone. */
fun rideDirection(directionLabel: String?, headsign: String?, lineLongName: String?): RideDirection {
    if (directionLabel.isNullOrEmpty()) return RideDirection(headsign?.ifEmpty { null } ?: lineLongName, null)
    return RideDirection(directionLabel, headsign?.takeIf { it.isNotEmpty() && !it.equals(directionLabel, ignoreCase = true) })
}

/** The timeline rail's mode colours (shade 500); anything else is parchment. */
private val RAIL_MODE_COLORS = mapOf(
    "walking" to PaletteHue.Cobalt,
    "driving" to PaletteHue.Violet,
    "cycling" to PaletteHue.Forest,
    "biking" to PaletteHue.Forest,
    "transit" to PaletteHue.Parchment,
    "truck" to PaletteHue.Compass,
)

fun modeColor(mode: String): String = "#%06x".format((RAIL_MODE_COLORS[mode] ?: PaletteHue.Parchment).ramp[5] and 0xFFFFFF)

/** A segment's own stretch of rail: the line's colour, else its mode's. */
fun segmentRail(mode: String, lineColor: String?): String = lineColor?.takeIf { it.isNotEmpty() }?.let(::routeHex) ?: modeColor(mode)

/** The rail's colour from the nearest segment in the given direction, or null for the empty rail. */
fun <E> railColorAt(entries: List<E>, index: Int, above: Boolean, segmentOf: (E) -> Pair<String, String?>?): String? {
    val step = if (above) -1 else 1
    var j = index + step
    while (j in entries.indices) {
        segmentOf(entries[j])?.let { (mode, lineColor) -> return segmentRail(mode, lineColor) }
        j += step
    }
    return null
}
