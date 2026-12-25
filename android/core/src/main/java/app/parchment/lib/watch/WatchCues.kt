package app.parchment.lib.watch

import app.parchment.lib.directions.ManeuverKind
import app.parchment.lib.guidance.Announcement
import app.parchment.lib.guidance.AnnouncementPhase
import app.parchment.lib.guidance.TransitEvent

/** The wrist tap for an announcement: the prepare and now of each turn, a change of mode, getting off, arriving and rerouting. */
fun watchCue(announcement: Announcement, id: String): WatchCue? = when (announcement) {
    is Announcement.Maneuver -> when (announcement.phase) {
        AnnouncementPhase.Prepare -> WatchCue(CueKind.Prepare, cueTurn(announcement.step.kind), id)
        AnnouncementPhase.Now -> WatchCue(CueKind.Now, cueTurn(announcement.step.kind), id)
        else -> null
    }
    is Announcement.Arrived -> WatchCue(CueKind.Arrive, CueTurn.Other, id)
    is Announcement.Transit -> if (announcement.event == TransitEvent.AlightNow) WatchCue(CueKind.GetOff, CueTurn.Other, id) else null
    is Announcement.Handoff -> WatchCue(CueKind.Now, CueTurn.Other, id)
    Announcement.Reroute -> WatchCue(CueKind.Reroute, CueTurn.Other, id)
    else -> null
}

/** Keeps, merges and roundabouts tap as "other", as turns that aren't a clear left or right. */
fun cueTurn(kind: ManeuverKind): CueTurn = when (kind) {
    ManeuverKind.Left, ManeuverKind.SlightLeft, ManeuverKind.SharpLeft -> CueTurn.Left
    ManeuverKind.Right, ManeuverKind.SlightRight, ManeuverKind.SharpRight -> CueTurn.Right
    ManeuverKind.Straight -> CueTurn.Straight
    ManeuverKind.UTurn -> CueTurn.UTurn
    else -> CueTurn.Other
}
