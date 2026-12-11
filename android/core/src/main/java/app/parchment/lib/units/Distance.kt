package app.parchment.lib.units

import android.icu.util.LocaleData
import android.icu.util.ULocale
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToLong

private const val FEET_PER_METRE = 3.28084
private const val METRES_PER_MILE = 1609.344

/** Like the web's `useUnits().formatDistance`: whole metres below 1 km, then km to [precision] decimals; whole feet below 528 ft, then miles. */
fun formatDistance(metres: Double, metric: Boolean, locale: Locale = Locale.getDefault(), precision: Int = 1): String {
    fun number(value: Double, digits: Int) = NumberFormat.getNumberInstance(locale).apply {
        minimumFractionDigits = digits
        maximumFractionDigits = digits
    }.format(value)
    if (metric) {
        return if (metres < 1000) "${number(metres.roundToLong().toDouble(), 0)} m" else "${number(metres / 1000, precision)} km"
    }
    val feet = metres * FEET_PER_METRE
    return if (feet < 528) "${number(feet.roundToLong().toDouble(), 0)} ft" else "${number(metres / METRES_PER_MILE, precision)} mi"
}

/** The device's measurement system, until the app has a units setting. */
fun deviceUsesMetric(locale: Locale = Locale.getDefault()) =
    LocaleData.getMeasurementSystem(ULocale.forLocale(locale)) == LocaleData.MeasurementSystem.SI

/** Like the web's `useUnits().formatElevation`: whole metres, or whole feet. */
fun formatElevation(metres: Double, metric: Boolean): String =
    if (metric) "${metres.roundToLong()} m" else "${(metres * FEET_PER_METRE).roundToLong()} ft"
