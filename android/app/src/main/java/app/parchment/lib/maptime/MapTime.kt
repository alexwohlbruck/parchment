package app.parchment.lib.maptime

import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import kotlinx.serialization.Serializable

/** Minutes since local midnight, the time slider's unit. */
fun minutesOfDay(time: ZonedDateTime) = time.hour * 60 + time.minute

/** Monday-first day index, matching Portolan's acts masks. */
fun weekdayIndex(time: ZonedDateTime) = time.dayOfWeek.value - 1

/** The next occurrence of [day] (Monday-first) at [minutes] past midnight, counted from [from]. */
fun dateAtDaySlot(day: Int, minutes: Int, from: ZonedDateTime): ZonedDateTime {
    val delta = ((day - weekdayIndex(from)) % 7 + 7) % 7
    return from.plusDays(delta.toLong())
        .truncatedTo(ChronoUnit.DAYS)
        .withHour(minutes / 60)
        .withMinute(minutes % 60)
}

/** A built-in layer whose drawing changes with the time; null [appearances] means every appearance reads it. */
@Serializable
data class TemporalLayer(val groupId: String, val appearances: List<String>? = null)

/** The temporal layers currently showing in a way that reads the time, in declaration order. */
fun activeTemporalLayerIds(
    layers: List<TemporalLayer>,
    isVisible: (groupId: String) -> Boolean,
    appearanceOf: (groupId: String) -> String?,
): List<String> = layers
    .filter { isVisible(it.groupId) }
    .filter { layer -> layer.appearances?.let { appearanceOf(layer.groupId) in it } ?: true }
    .map { it.groupId }
