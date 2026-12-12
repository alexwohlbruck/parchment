package app.parchment.lib.widgets

import app.parchment.lib.i18n.Translate
import app.parchment.lib.transit.AlertQuery
import app.parchment.lib.transit.AlertTone
import app.parchment.lib.transit.BulletRoute
import app.parchment.lib.transit.alertLabel
import app.parchment.lib.transit.alertTone
import app.parchment.lib.transit.alertsFor
import app.parchment.lib.transit.isInEffect
import app.parchment.lib.transit.orderBullets
import app.parchment.lib.transit.worstAlert
import app.parchment.types.Coordinates
import app.parchment.types.ServiceAlert
import app.parchment.types.TransitRoute
import java.time.Instant
import kotlinx.serialization.Serializable

/** A line the user rides: on a saved stop or saved trip, or ridden in the last two weeks. [routeId] is feed-local. */
@Serializable
data class WatchedLine(val feedId: String?, val routeId: String, val name: String, val bullet: WidgetBullet) {
    val key get() = "${feedId.orEmpty()}|$routeId"

    /** The line's page, when its feed is known. */
    val path get() = feedId?.let { "/transit/route/$it/$routeId" }
}

/** Something wrong on a watched line: the worst alert in effect on it, its effect in a word or two and the agency's headline. */
@Serializable
data class LineProblem(val line: WatchedLine, val label: String, val header: String, val severe: Boolean)

/** Lines from boards at the user's saved stops, once each, a line without a long name going by its bullet. */
fun watchedLines(boards: List<NearbyBoard>, bullet: (TransitRoute, Coordinates) -> WidgetBullet): List<WatchedLine> =
    namedLines(boards.flatMap { board -> board.departures.map { WatchedLine(board.feedId, it.route.id, it.route.longName.orEmpty(), bullet(it.route, Coordinates(board.lat, board.lng))) } })

/** Once each, in bullet order, a line without a long name going by its bullet. */
fun namedLines(lines: List<WatchedLine>): List<WatchedLine> =
    orderBullets(lines.distinctBy { it.key }.map { if (it.name.isEmpty()) it.copy(name = it.bullet.label) else it }) {
        BulletRoute(it.bullet.label, it.bullet.color, id = it.routeId)
    }

/** The saved stops' and trips' lines with those ridden lately, once each. */
fun watchedWithRides(saved: List<WatchedLine>, ridden: List<WatchedLine>): List<WatchedLine> = namedLines(saved + ridden)

/** The watched lines with a warning or worse in effect, severe first; an alert from another feed doesn't count. */
fun lineProblems(lines: List<WatchedLine>, alerts: List<ServiceAlert>, nowMs: Long, t: Translate): List<LineProblem> {
    val live = alerts.filter { isInEffect(it, Instant.ofEpochMilli(nowMs)) && alertTone(it) != AlertTone.Info }
    return lines.mapNotNull { line ->
        val own = live.filter { it.feedId.isEmpty() || line.feedId == null || it.feedId == line.feedId }
        val worst = worstAlert(alertsFor(own, routeId = line.routeId).filter { alert -> alert.informedEntities.any { it.routeId == line.routeId } })
            ?: return@mapNotNull null
        LineProblem(line, alertLabel(worst, t), worst.header, alertTone(worst) == AlertTone.Severe)
    }.sortedByDescending { it.severe }
}

/** One question per feed: its watched routes. */
fun lineAlertQueries(lines: List<WatchedLine>): List<AlertQuery> =
    lines.groupBy { it.feedId.orEmpty() }.toSortedMap().map { (feed, group) -> AlertQuery(feed.ifEmpty { null }, routeIds = group.map { it.routeId }) }
