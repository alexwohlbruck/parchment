package app.parchment.wear.lib.transit

import app.parchment.lib.i18n.Translate
import app.parchment.lib.time.formatDurationLong
import app.parchment.lib.watch.WatchContext
import app.parchment.lib.watch.WatchPlace
import app.parchment.lib.widgets.LeaveByDestination
import app.parchment.lib.widgets.LeaveByKind
import app.parchment.lib.widgets.LeaveByStatus
import app.parchment.lib.widgets.LeavePlan
import app.parchment.lib.widgets.LeaveRide
import app.parchment.lib.widgets.WidgetBullet
import app.parchment.lib.widgets.leaveByStatus
import app.parchment.lib.widgets.leaveCountdown
import app.parchment.wear.lib.directions.RoutePlan

/** A frequent as 23i's Leave by names it. */
fun leaveByDestination(place: WatchPlace): LeaveByDestination = LeaveByDestination(
    id = place.id,
    kind = when (place.kind) {
        "home" -> LeaveByKind.Home
        "work" -> LeaveByKind.Work
        "school" -> LeaveByKind.School
        null -> LeaveByKind.Place
        else -> LeaveByKind.Custom
    },
    name = place.name,
    lat = place.lat,
    lng = place.lng,
    path = place.path,
)

/** Where Leave by can send the user from the phone's context: its frequents, then the saved trips leaving soon. */
fun leaveByCandidates(context: WatchContext): Pair<List<LeaveByDestination>, List<LeaveByDestination>> =
    context.frequents.map(::leaveByDestination) to context.upcomingTrips

/** The watch's own plan as Leave by reads it; null without a departure to leave for (a walk or a drive just goes). */
fun leavePlanOf(plan: RoutePlan, mode: String): LeavePlan? {
    val ride = plan.firstRide ?: return null
    val arrive = plan.arriveAt ?: return null
    val leave = plan.leaveBy ?: return null
    val rides = listOf(LeaveRide(WidgetBullet(ride.line.name, ride.line.colour, ride.line.textColour), ride.departAt.toEpochMilli(), ride.stop))
    return LeavePlan(leave.toEpochMilli(), arrive.toEpochMilli(), mode, rides)
}

/** *Leave in 6 min*, *Leave now* or *You're late by 4 min*, as the widget words it; null once the plan has gone. */
fun leaveByText(plan: LeavePlan, arriveByMs: Long?, nowMs: Long, t: Translate): String? {
    val minutes = { m: Int -> formatDurationLong(m * 60.0, t("directions.duration.hoursLong"), t("directions.duration.minutes")) }
    return when (val status = leaveByStatus(plan, arriveByMs, nowMs) ?: return null) {
        is LeaveByStatus.LeaveIn -> t("platform.widget.leaveBy.leaveIn", mapOf("duration" to minutes(leaveCountdown(status.leaveMs, nowMs).minutes)))
        LeaveByStatus.LeaveNow -> t("platform.widget.leaveBy.leaveNow")
        is LeaveByStatus.Late -> t("platform.widget.leaveBy.late", mapOf("duration" to minutes(status.minutes)))
    }
}
