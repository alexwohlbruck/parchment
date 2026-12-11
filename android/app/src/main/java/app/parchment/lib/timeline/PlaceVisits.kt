package app.parchment.lib.timeline

import app.parchment.types.PlaceVisitSummary
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import kotlin.math.roundToInt

// The labels and grouping of `usePlaceVisitHistory.ts` and `PlaceVisitHistoryTab.vue`.

data class PlaceVisitDay(val key: String, val visits: List<PlaceVisitSummary>)

/** `directions.duration.*` in the app's language. */
data class DurationWords(val minutes: String, val hours: String, val hourMinutes: String, val hoursLong: String, val seconds: String)

object PlaceVisits {
    /** `{n} min` under an hour, `{n} hr` under 48 hours, else whole days. */
    fun totalDuration(seconds: Double, words: DurationWords, days: (Int) -> String): String {
        if (seconds < 3600) return "${(seconds / 60).roundToInt()} ${words.minutes}"
        val hours = (seconds / 3600).roundToInt()
        if (hours < 48) return "$hours ${words.hoursLong}"
        return days((hours / 24.0).roundToInt())
    }

    /** Seconds under a minute, minutes under an hour, else hours and minutes; the server's duration, else end minus start. */
    fun visitDuration(visit: PlaceVisitSummary, words: DurationWords, now: Instant = Instant.now()): String {
        val sec = visit.duration ?: maxOf(
            0.0,
            Duration.between(TimelineDays.parse(visit.startTime) ?: now, TimelineDays.parse(visit.endTime) ?: now).toMillis() / 1000.0,
        )
        if (sec < 60) return "${sec.roundToInt()}${words.seconds}"
        if (sec < 3600) return "${(sec / 60).roundToInt()} ${words.minutes}"
        val hours = (sec / 3600).toInt()
        val minutes = ((sec % 3600) / 60).roundToInt()
        return if (minutes > 0) "$hours${words.hours} $minutes${words.hourMinutes}" else "$hours${words.hours}"
    }

    /** By the local day each visit began, newest day first, keeping the server's order inside a day. */
    fun byDay(visits: List<PlaceVisitSummary>, zone: ZoneId = ZoneId.systemDefault()): List<PlaceVisitDay> {
        val groups = linkedMapOf<String, MutableList<PlaceVisitSummary>>()
        for (visit in visits) {
            val start = TimelineDays.parse(visit.startTime) ?: continue
            groups.getOrPut(TimelineRanges.dayKey(start, zone)) { mutableListOf() } += visit
        }
        return groups.keys.sortedDescending().map { PlaceVisitDay(it, groups.getValue(it)) }
    }
}
