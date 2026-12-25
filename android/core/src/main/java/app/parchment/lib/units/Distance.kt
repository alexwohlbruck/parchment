package app.parchment.lib.units

import android.icu.util.LocaleData
import android.icu.util.ULocale
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToLong

private const val FEET_PER_METRE = 3.28084
private const val METRES_PER_MILE = 1609.344
private const val WHOLE_FROM = 10.0

/**
 * Like the web's `useUnits().formatDistance`: whole metres below 1 km, then km to [precision] decimals; whole feet below
 * 528 ft, then miles. From 10 km or 10 mi the number is whole, as Google Maps reads "533 mi".
 */
fun formatDistance(metres: Double, metric: Boolean, locale: Locale = Locale.getDefault(), precision: Int = 1): String {
    fun number(value: Double, digits: Int) = NumberFormat.getNumberInstance(locale).apply {
        minimumFractionDigits = digits
        maximumFractionDigits = digits
    }.format(value)
    fun large(value: Double) = number(value, if (value >= WHOLE_FROM) 0 else precision)
    if (metric) {
        return if (metres < 1000) "${number(metres.roundToLong().toDouble(), 0)} m" else "${large(metres / 1000)} km"
    }
    val feet = metres * FEET_PER_METRE
    return if (feet < 528) "${number(feet.roundToLong().toDouble(), 0)} ft" else "${large(metres / METRES_PER_MILE)} mi"
}

/** The device's measurement system, until the app has a units setting. */
fun deviceUsesMetric(locale: Locale = Locale.getDefault()) =
    LocaleData.getMeasurementSystem(ULocale.forLocale(locale)) == LocaleData.MeasurementSystem.SI

/** Like the web's `useUnits().formatElevation`: whole metres, or whole feet. */
fun formatElevation(metres: Double, metric: Boolean): String =
    if (metric) "${metres.roundToLong()} m" else "${(metres * FEET_PER_METRE).roundToLong()} ft"
