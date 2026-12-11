package app.parchment.lib.offline

import java.time.LocalDate
import java.time.ZoneId

/** Port of `keep-until.ts`: areas are kept until a local calendar day, as `YYYY-MM-DD`. */
object KeepUntil {
    fun localDay(date: LocalDate): String = date.toString()

    fun today(zone: ZoneId = ZoneId.systemDefault()): LocalDate = LocalDate.now(zone)

    /** An area kept until a day stays through the whole of that day. */
    fun isExpired(keepUntil: String?, today: LocalDate = today()): Boolean = keepUntil != null && keepUntil < localDay(today)

    fun date(day: String): LocalDate? = runCatching { LocalDate.parse(day) }.getOrNull()

    enum class Preset(val days: Long) {
        Week(7), Month(30), Months3(90), Year(365);

        val key: String get() = "offlineMaps.keep.${name.replaceFirstChar { it.lowercase() }}"

        fun day(today: LocalDate = today()): String = localDay(today.plusDays(days))
    }
}
