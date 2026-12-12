package app.parchment.lib.widgets

import app.parchment.lib.geo.distanceMeters
import app.parchment.types.Coordinates
import java.time.Instant
import java.time.ZoneId
import kotlinx.serialization.Serializable

/** When a place is open, as epoch milliseconds. */
@Serializable
data class OpenSpan(val startMs: Long, val endMs: Long)

/** A saved place Want to go may suggest: where it is, its photo file, and when it's open over the next week. */
@Serializable
data class WantToGoPlace(val id: String, val name: String, val path: String, val lat: Double, val lng: Double, val photo: String? = null, val open: List<OpenSpan>)

/** A suggestion: the place, when it closes (null when not today), and the walk there in seconds. */
data class WantToGoPick(val place: WantToGoPlace, val closesMs: Long?, val walkSeconds: Double?)

/** A place closing within this isn't worth setting out for. */
const val WANT_TO_GO_CLOSING_SOON_MS = 30 * 60_000L
private const val WALK_SPEED = 1.3
private const val MAX_DISTANCE_M = 5_000.0
private val LIST_WORDS = listOf("want", "wish", "to do", "todo", "to-do", "try", "visit", "bucket", "quiero", "pendiente")
private val LIST_ICONS = setOf("ListTodo", "ListChecks", "ClipboardList", "Flag", "Bookmark", "Sparkles", "Star", "flag", "star")

/** The list Want to go draws from: one named or iconned as a to-do list, else the largest. */
fun <C> wantToGoCollection(collections: List<C>, name: (C) -> String, icon: (C) -> String?, count: (C) -> Int): C? =
    collections.firstOrNull { c -> name(c).lowercase().let { words -> LIST_WORDS.any { it in words } } }
        ?: collections.firstOrNull { icon(it) in LIST_ICONS }
        ?: collections.filter { count(it) > 0 }.maxByOrNull(count)

/** When a place is open over the next [days], from weekly hours (0 = Sunday, "HH:mm") in its zone; a close at or before the open runs past midnight. */
fun openSpans(weekly: List<Triple<Int, String, String>>, zone: ZoneId, nowMs: Long, days: Int = 7): List<OpenSpan> {
    val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
    val minutes = { text: String -> text.split(':').mapNotNull { it.toIntOrNull() }.takeIf { it.size >= 2 }?.let { it[0] * 60 + it[1] } }
    return (-1 until days).flatMap { offset ->
        val date = today.plusDays(offset.toLong())
        val weekday = date.dayOfWeek.value % 7
        weekly.filter { it.first == weekday }.mapNotNull { (_, openText, closeText) ->
            val open = minutes(openText) ?: return@mapNotNull null
            val close = minutes(closeText) ?: return@mapNotNull null
            val midnight = date.atStartOfDay(zone)
            OpenSpan(midnight.plusMinutes(open.toLong()).toInstant().toEpochMilli(), midnight.plusMinutes((if (close <= open) close + 24 * 60 else close).toLong()).toInstant().toEpochMilli())
        }
    }.filter { it.endMs > nowMs }.sortedBy { it.startMs }
}

/** Open now, not closing within half an hour, and within reach: nearest first, then the one open longest. */
fun wantToGoPicks(places: List<WantToGoPlace>, here: Coordinates?, nowMs: Long): List<WantToGoPick> = places.mapNotNull { place ->
    val span = place.open.firstOrNull { it.startMs <= nowMs && it.endMs > nowMs }?.takeIf { it.endMs - nowMs > WANT_TO_GO_CLOSING_SOON_MS } ?: return@mapNotNull null
    val distance = here?.let { distanceMeters(Coordinates(place.lat, place.lng), it) }
    if (distance != null && distance > MAX_DISTANCE_M) return@mapNotNull null
    val closes = place.open.firstOrNull { it.startMs <= span.endMs && it.endMs > span.endMs }?.endMs ?: span.endMs
    WantToGoPick(place, closes.takeIf { it - nowMs <= 24 * 3_600_000L }, distance?.div(WALK_SPEED))
}.sortedWith { a, b ->
    val wa = a.walkSeconds
    val wb = b.walkSeconds
    if (wa != null && wb != null && kotlin.math.abs(wa - wb) > 60) wa.compareTo(wb) else (b.closesMs ?: Long.MAX_VALUE).compareTo(a.closesMs ?: Long.MAX_VALUE)
}
