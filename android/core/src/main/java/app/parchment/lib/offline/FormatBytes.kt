package app.parchment.lib.offline

import android.icu.number.NumberFormatter
import android.icu.number.Precision
import android.icu.util.MeasureUnit
import java.math.RoundingMode
import java.util.Locale

private val UNITS = listOf(MeasureUnit.BYTE, MeasureUnit.KILOBYTE, MeasureUnit.MEGABYTE, MeasureUnit.GIGABYTE)

/** Port of `format-bytes.ts`: decimal steps of 1,000, one fraction digit under 10 MB or GB, in the locale's short units. */
fun formatBytes(bytes: Double, locale: Locale = Locale.getDefault()): String {
    var value = bytes
    var unit = 0
    while (value >= 1000 && unit < UNITS.size - 1) {
        value /= 1000
        unit++
    }
    return NumberFormatter.withLocale(locale)
        .unit(UNITS[unit])
        .unitWidth(NumberFormatter.UnitWidth.SHORT)
        .precision(Precision.maxFraction(if (value < 10 && unit > 1) 1 else 0))
        .roundingMode(RoundingMode.HALF_UP)
        .format(value)
        .toString()
}
