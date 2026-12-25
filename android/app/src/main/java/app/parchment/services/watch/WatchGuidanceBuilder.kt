package app.parchment.services.watch

import app.parchment.lib.directions.ManeuverKind
import app.parchment.lib.guidance.TransitStage
import app.parchment.lib.guidance.lanesAhead
import app.parchment.lib.watch.toWatch
import app.parchment.lib.guidance.bannerRoad
import app.parchment.lib.guidance.stageNotice
import app.parchment.lib.i18n.Translate
import app.parchment.lib.time.formatDurationLong
import app.parchment.lib.watch.WatchCue
import app.parchment.lib.watch.WatchGuidanceState
import app.parchment.lib.watch.WatchLine
import app.parchment.lib.watch.WatchTransit
import app.parchment.lib.watch.watchStageId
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
    val then = summary?.then?.takeIf { content.maneuver != null }
    val stage = state.transit
    val notice = stage?.let { stageNotice(it, content.line?.name, nowMs.toDouble(), t) }
    val handoff = state.handoff?.toWatch(t)
    return WatchGuidanceState(
        active = state.isActive,
        mode = state.travelMode,
        destinationName = state.destinationLabel,
        headline = notice?.first ?: handoff?.text ?: content.title,
        road = notice?.second ?: content.title.takeIf { content.maneuver != null },
        distanceText = content.shortText.takeIf { content.maneuver != null },
        distanceMeters = summary?.distanceToNext,
        maneuverIcon = content.maneuver?.kind?.id,
        exit = summary?.next?.instruction?.exitNumber?.takeIf { content.maneuver?.kind == ManeuverKind.Roundabout },
        lanes = state.progress?.let { lanesAhead(state.lanePlans, summary?.next, summary?.distanceToNext, it.puck.speed) }?.toWatch(),
        nextHeadline = then?.let { bannerRoad(it.instruction, it.kind, state.destinationLabel, t) },
        nextManeuverIcon = then?.kind?.id,
        arrivalTime = summary?.remainingSeconds?.let { seconds ->
            val time = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(nowMs + (seconds * 1000).toLong()))
            t("guidance.background.eta", mapOf("time" to time))
        },
        arrivesAt = summary?.remainingSeconds?.let { nowMs + (it * 1000).toLong() },
        remainingText = summary?.remainingSeconds?.let { formatDurationLong(it, t("directions.duration.hoursLong"), t("directions.duration.minutes")) },
        progress = content.progress,
        transit = stage?.let { s ->
            WatchTransit(
                stage = watchStageId(s),
                line = content.line?.let { WatchLine(it.name, it.color, it.textColor, it.routeType) },
                departureAt = content.countdownAt,
                stopsLeft = (s as? TransitStage.Riding)?.stopsLeft,
                boardStop = (s as? TransitStage.Boarding)?.stop,
                alightStop = (s as? TransitStage.Riding)?.alight,
            )
        },
        handoff = handoff,
        bar = content.bar,
        chip = content.shortText,
        muted = muted,
        rerouting = state.status == GuidanceStatus.Rerouting,
        arrived = state.status == GuidanceStatus.Arrived,
        cue = cue,
        sentAt = nowMs,
    )
}
