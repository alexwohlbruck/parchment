package app.parchment.lib.directions

import kotlin.math.roundToInt

// The web's lib/directions/trip-chips.ts: the leg strip under a trip in the list, "walk 5 › B45 › walk 2".

data class ChipSegment(
    val mode: String,
    val duration: Double? = null,
    val waitSeconds: Double? = null,
    val routeType: String? = null,
    val lineName: String? = null,
    val lineColor: String? = null,
    val lineTextColor: String? = null,
)

sealed interface TripChip {
    data class Walk(val minutes: Int) : TripChip
    data class Transit(val label: String?, val routeType: String?, val color: String?, val textColor: String?) : TripChip
    data class Vehicle(val mode: String, val minutes: Int) : TripChip
}

fun tripChips(segments: List<ChipSegment>): List<TripChip> {
    val chips = mutableListOf<TripChip>()
    for (seg in segments) {
        val minutes = (movingDuration(seg.duration, seg.waitSeconds) / 60).roundToInt()
        when (seg.mode) {
            "walking" -> {
                // A walk that rounds to nothing is a doorway, not a leg.
                if (minutes < 1) continue
                val last = chips.lastOrNull()
                if (last is TripChip.Walk) chips[chips.lastIndex] = TripChip.Walk(last.minutes + minutes) else chips += TripChip.Walk(minutes)
            }
            "transit" -> chips += TripChip.Transit(
                seg.lineName?.ifEmpty { null },
                seg.routeType,
                seg.lineColor?.ifEmpty { null },
                seg.lineTextColor?.ifEmpty { null },
            )
            else -> chips += TripChip.Vehicle(seg.mode, minutes)
        }
    }
    return chips
}
