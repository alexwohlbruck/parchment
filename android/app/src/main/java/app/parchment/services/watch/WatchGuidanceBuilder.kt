package app.parchment.services.watch

import app.parchment.lib.directions.ManeuverKind
import app.parchment.lib.guidance.Announcement
import app.parchment.lib.guidance.AnnouncementPhase
import app.parchment.lib.guidance.TransitEvent
import app.parchment.lib.guidance.TransitStage
import app.parchment.lib.guidance.bannerRoad
import app.parchment.lib.guidance.stageNotice
import app.parchment.lib.i18n.Translate
import app.parchment.lib.time.formatDurationLong
import app.parchment.lib.watch.CueKind
import app.parchment.lib.watch.CueTurn
import app.parchment.lib.watch.WatchCue
import app.parchment.lib.watch.WatchGuidanceState
import app.parchment.lib.watch.WatchLine
import app.parchment.lib.watch.WatchTransit
import app.parchment.services.guidance.GuidanceNotificationContent
import app.parchment.stores.guidance.GuidanceState
import app.parchment.stores.guidance.GuidanceStatus
import java.text.DateFormat
import java.util.Date

/** The guidance state the watch mirrors, from the notification's own content so both read the same (31c). */
fun watchGuidanceState(
    state: GuidanceState,
    content: GuidanceNotificationContent,
    muted: Boolean,
    t: Translate,
    cue: WatchCue?,
    nowMs: Long = System.currentTimeMillis(),
): WatchGuidanceState {
    val summary = state.progress?.summary
    val then = summary?.then?.takeIf { content.kind != null }
    val stage = state.transit
    val notice = stage?.let { stageNotice(it, content.line?.name, nowMs.toDouble(), t) }
    return WatchGuidanceState(
        active = state.isActive,
        mode = state.travelMode,
        destinationName = state.destinationLabel,
        headline = notice?.first ?: content.title,
        road = notice?.second ?: content.title.takeIf { content.kind != null },
        distanceText = content.shortText.takeIf { content.kind != null },
        distanceMeters = summary?.distanceToNext,
        maneuverIcon = content.kind?.id,
        nextHeadline = then?.let { bannerRoad(it.instruction, it.kind, state.destinationLabel, t) },
        nextManeuverIcon = then?.kind?.id,
        arrivalTime = summary?.remainingSeconds?.let { seconds ->
            val time = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(nowMs + (seconds * 1000).toLong()))
            t("guidance.background.eta", mapOf("time" to time))
        },
        remainingText = summary?.remainingSeconds?.let { formatDurationLong(it, t("directions.duration.hoursLong"), t("directions.duration.minutes")) },
        progress = content.progress,
        transit = stage?.let { s ->
            WatchTransit(
                stage = s::class.simpleName.orEmpty().replaceFirstChar(Char::lowercase),
                line = content.line?.let { WatchLine(it.name, it.color, it.textColor, it.routeType) },
                departureAt = content.countdownAt,
                stopsLeft = (s as? TransitStage.Riding)?.stopsLeft,
                boardStop = (s as? TransitStage.Boarding)?.stop,
                alightStop = (s as? TransitStage.Riding)?.alight,
            )
        },
        muted = muted,
        rerouting = state.status == GuidanceStatus.Rerouting,
        arrived = state.status == GuidanceStatus.Arrived,
        cue = cue,
        sentAt = nowMs,
    )
}

/** The wrist tap for an announcement: the prepare and now of each turn, getting off, arriving and rerouting. */
fun watchCue(announcement: Announcement, id: String): WatchCue? = when (announcement) {
    is Announcement.Maneuver -> when (announcement.phase) {
        AnnouncementPhase.Prepare -> WatchCue(CueKind.Prepare, cueTurn(announcement.step.kind), id)
        AnnouncementPhase.Now -> WatchCue(CueKind.Now, cueTurn(announcement.step.kind), id)
        else -> null
    }
    is Announcement.Arrived -> WatchCue(CueKind.Arrive, CueTurn.Other, id)
    is Announcement.Transit -> if (announcement.event == TransitEvent.AlightNow) WatchCue(CueKind.GetOff, CueTurn.Other, id) else null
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
