package app.parchment.components.widgets

import android.content.Context
import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import app.parchment.R
import app.parchment.lib.widgets.NearbyLine
import app.parchment.lib.widgets.NearbyStation
import app.parchment.lib.widgets.nearbyAt
import app.parchment.services.platform.PlatformIntents
import app.parchment.services.widgets.WidgetRefreshWorker
import java.util.Date

/**
 * Nearby departures (23i): the nearest one or two stations to the last fix, or the saved stops when it's old, one row per
 * line and direction. Tapping a line opens its station; tapping the station's name fetches again.
 */
class NearbyDeparturesWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(SMALL, WIDE, LARGE))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val container = context.container
        val snapshot = container.platformSnapshot.snapshot.value
        val cache = container.widgetStore.cache().nearby
        val stations = cache?.let { nearbyAt(System.currentTimeMillis(), it.stations) }.orEmpty()
        val strings = context.strings
        val message = when {
            !snapshot.signedIn -> strings.t("platform.widget.signIn")
            stations.isNotEmpty() -> null
            cache != null && !cache.located && snapshot.stops.isEmpty() -> strings.t("platform.widget.noLocation")
            else -> strings.t("platform.widget.nearby.none")
        }
        provideContent {
            GlanceTheme {
                if (message != null) WidgetMessage(message, openApp(context)) else Content(context, stations)
            }
        }
    }

    @Composable
    private fun Content(context: Context, stations: List<NearbyStation>) {
        val size = LocalSize.current
        Column(GlanceModifier.fillMaxSize().background(GlanceTheme.colors.widgetBackground).cornerRadius(WIDGET_CORNER).padding(14.dp)) {
            when {
                size.width < WIDE.width -> Small(context, stations.first())
                size.height >= LARGE.height -> stations.take(2).forEachIndexed { i, station ->
                    if (i > 0) Spacer(GlanceModifier.height(10.dp))
                    Station(context, station, rows = if (stations.size > 1) 5 else 10)
                }
                else -> Station(context, stations.first(), rows = 4)
            }
        }
    }

    @Composable
    private fun Header(context: Context, station: NearbyStation) {
        Row(GlanceModifier.fillMaxWidth().clickable(actionRunCallback<RefreshNearby>()), verticalAlignment = Alignment.CenterVertically) {
            Image(
                ImageProvider(R.drawable.ic_train),
                contentDescription = context.strings.t("platform.widget.refresh"),
                colorFilter = ColorFilter.tint(GlanceTheme.colors.primary),
                modifier = GlanceModifier.size(14.dp),
            )
            Spacer(GlanceModifier.width(6.dp))
            Text(
                station.name,
                style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 13.sp, fontWeight = FontWeight.Medium),
                maxLines = 1,
            )
        }
    }

    @Composable
    private fun Station(context: Context, station: NearbyStation, rows: Int) {
        val open = actionStartActivity(PlatformIntents.openPath(context, station.path))
        Column(GlanceModifier.fillMaxWidth()) {
            Header(context, station)
            Column(GlanceModifier.fillMaxWidth()) {
                station.lines.take(rows).forEach { line ->
                    Column(GlanceModifier.fillMaxWidth().padding(top = 6.dp)) { LineRow(context, line, open) }
                }
            }
        }
    }

    @Composable
    private fun LineRow(context: Context, line: NearbyLine, open: Action) {
        Row(GlanceModifier.fillMaxWidth().height(26.dp).clickable(open), verticalAlignment = Alignment.CenterVertically) {
            Bullet(context, line)
            Spacer(GlanceModifier.width(8.dp))
            Text(line.headsign, style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 14.sp), maxLines = 1, modifier = GlanceModifier.defaultWeight())
            Spacer(GlanceModifier.width(8.dp))
            Text(
                time(context, line.departuresMs.first()),
                style = TextStyle(color = if (line.realtime) GlanceTheme.colors.primary else GlanceTheme.colors.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Medium),
                maxLines = 1,
            )
            line.departuresMs.drop(1).takeIf { it.isNotEmpty() }?.let { later ->
                Spacer(GlanceModifier.width(6.dp))
                Text(later.joinToString(", ") { time(context, it) }, style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp), maxLines = 1)
            }
        }
    }

    /** The line's bullet, with the warning glyph on it while an alert is in effect. */
    @Composable
    private fun Bullet(context: Context, line: NearbyLine, height: Int = 20) {
        Box(contentAlignment = Alignment.TopEnd) {
            Box(GlanceModifier.padding(top = 3.dp, end = 4.dp)) { BulletRow(context, listOf(line.bullet), height.dp) }
            if (line.alert) {
                Image(ImageProvider(R.drawable.ic_warning), contentDescription = null, colorFilter = ColorFilter.tint(GlanceTheme.colors.error), modifier = GlanceModifier.size(11.dp))
            }
        }
    }

    @Composable
    private fun Small(context: Context, station: NearbyStation) {
        val line = station.lines.first()
        Column(GlanceModifier.fillMaxSize().clickable(actionStartActivity(PlatformIntents.openPath(context, station.path)))) {
            Header(context, station)
            Spacer(GlanceModifier.defaultWeight())
            Row(verticalAlignment = Alignment.CenterVertically) {
                Bullet(context, line, height = 24)
                Spacer(GlanceModifier.width(8.dp))
                Text(line.headsign, style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Medium), maxLines = 2)
            }
            Spacer(GlanceModifier.height(4.dp))
            Countdown(context, line.departuresMs.first(), soon = line.realtime)
            line.departuresMs.drop(1).takeIf { it.isNotEmpty() }?.let { later ->
                Text(later.joinToString(", ") { time(context, it) }, style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp), maxLines = 1)
            }
        }
    }

    private fun time(context: Context, ms: Long): String = DateFormat.getTimeFormat(context).format(Date(ms))

    companion object {
        private val SMALL = DpSize(110.dp, 110.dp)
        private val WIDE = DpSize(250.dp, 110.dp)
        private val LARGE = DpSize(250.dp, 280.dp)
    }
}

class RefreshNearby : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        WidgetRefreshWorker.refreshNow(context)
    }
}

class NearbyDeparturesWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = NearbyDeparturesWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        startRefreshing(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        startRefreshing(context)
    }
}
