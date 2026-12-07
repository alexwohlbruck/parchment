package app.parchment.lib.guidance

import app.parchment.lib.transit.BoardingPosition
import app.parchment.lib.transit.boardingTarget
import app.parchment.lib.transit.waitWalkSeconds

// From the web's lib/guidance/transit-announcement.ts.

data class AnnouncedRide(
    val lineName: String? = null,
    val headsign: String? = null,
    val directionLabel: String? = null,
    val boardingPosition: BoardingPosition? = null,
)

/** What to say for a transit event: the line, the stop it concerns, and where to stand while waiting. */
fun transitAnnouncement(stage: TransitStage, event: TransitEvent, ride: AnnouncedRide?, nowMs: Double): Announcement.Transit {
    val stop = when (stage) {
        is TransitStage.Riding -> stage.alight
        is TransitStage.MissedStop -> stage.alight
        is TransitStage.Boarding -> stage.stop
    }
    val position = ride?.boardingPosition
    val boarding = if (stage is TransitStage.Wait && position != null) {
        BoardingCue(position.section, boardingTarget(position), waitWalkSeconds(position, stage.departureMs, nowMs))
    } else {
        null
    }
    return Announcement.Transit(event, ride?.lineName.orEmpty(), ride?.headsign, ride?.directionLabel, stop, boarding)
}

/** Events the rider must not miss, felt as well as heard. */
fun isPressingTransitEvent(event: TransitEvent): Boolean =
    event == TransitEvent.AlightNow || event == TransitEvent.MissedVehicle || event == TransitEvent.MissedStop
