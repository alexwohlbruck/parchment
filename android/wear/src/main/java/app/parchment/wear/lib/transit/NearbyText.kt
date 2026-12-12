package app.parchment.wear.lib.transit

import app.parchment.lib.i18n.Translate
import app.parchment.lib.transit.getRouteBulletLabel
import app.parchment.lib.transit.resolveBullet
import app.parchment.lib.widgets.WidgetBullet
import app.parchment.types.TransitRoute

/** Whole minutes until [atMs], never negative. */
fun minutesUntil(atMs: Long, nowMs: Long): Long = ((atMs - nowMs) / 60_000).coerceAtLeast(0)

/** The next runs as the widget words them: *4, 12 min*, or *Now, 9 min* when the first is under a minute away. */
fun runsText(runsMs: List<Long>, nowMs: Long, t: Translate): String {
    val minutes = runsMs.map { minutesUntil(it, nowMs) }
    if (minutes.isEmpty()) return ""
    val numbers = minutes.mapIndexed { i, m -> if (i == 0 && m == 0L) t("place.transit.now") else "$m" }
    return if (minutes.last() == 0L) numbers.joinToString(", ") else "${numbers.joinToString(", ")} ${t("place.transit.min")}"
}

/** A line's bullet from its feed colours; the watch has no Portolan curation, so a feed's own lettering stands. */
fun routeBullet(route: TransitRoute, t: Translate): WidgetBullet {
    val resolved = resolveBullet(null, getRouteBulletLabel(route.shortName, route.longName, route.type, t), route.color, route.textColor)
    return WidgetBullet(resolved.label, resolved.color, resolved.textColor, resolved.shape.id)
}
