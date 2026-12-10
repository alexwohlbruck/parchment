package app.parchment.components.widgets

import android.content.Context
import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.components.CircleIconButton
import androidx.glance.appwidget.components.Scaffold
import androidx.glance.appwidget.components.TitleBar
import androidx.glance.appwidget.provideContent
import androidx.glance.layout.Alignment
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
import app.parchment.lib.platform.SnapshotPlace
import app.parchment.lib.widgets.WidgetDeparture
import app.parchment.lib.widgets.upcoming
import app.parchment.services.platform.PlatformIntents
import app.parchment.services.transit.lineBulletBitmap
import app.parchment.services.widgets.WidgetRefreshWorker
import java.util.Date

/**
 * Departures (23d): the next runs near a saved place, soonest first, with the line's bullet, the headsign and the
 * time, live times marked. Tapping opens the place; Refresh fetches again.
 */
class DeparturesWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(SMALL, WIDE, TALL))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val container = context.container
        val snapshot = container.platformSnapshot.snapshot.value
        val widgetId = GlanceAppWidgetManager(context).getAppWidgetId(id)
        val place = snapshot.place(container.widgetStore.placeFor(widgetId)) ?: defaultPlace(snapshot.places)
        val board = place?.let { container.widgetStore.cache().boards[it.id] }
        val message = emptyMessage(snapshot, place != null, context.strings)
        provideContent {
            GlanceTheme {
                if (message != null || place == null) WidgetMessage(message.orEmpty(), openApp(context))
                else Content(context, place, board?.departures.orEmpty())
            }
        }
    }

    @Composable
    private fun Content(context: Context, place: SnapshotPlace, departures: List<WidgetDeparture>) {
        val size = LocalSize.current
        val rows = upcoming(departures, System.currentTimeMillis(), if (size.height >= TALL.height) 4 else 2)
        val open = place.path?.let { actionStartActivity(PlatformIntents.openPath(context, it)) } ?: openApp(context)
        Scaffold(
            titleBar = {
                TitleBar(
                    startIcon = ImageProvider(R.drawable.ic_schedule),
                    title = place.label,
                    actions = {
                        CircleIconButton(
                            imageProvider = ImageProvider(R.drawable.ic_refresh),
                            contentDescription = context.strings.t("platform.widget.refresh"),
                            onClick = actionRunCallback<RefreshDepartures>(),
                            backgroundColor = null,
                        )
                    },
                )
            },
            modifier = GlanceModifier.clickable(open),
        ) {
            if (rows.isEmpty()) {
                Text(
                    context.strings.t("platform.widget.noDepartures"),
                    style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 14.sp),
                    modifier = GlanceModifier.padding(vertical = 8.dp),
                )
            } else {
                Column(GlanceModifier.fillMaxSize()) {
                    rows.forEachIndexed { i, run ->
                        if (i > 0) Spacer(GlanceModifier.height(4.dp))
                        DepartureLine(context, run, GlanceModifier.clickable(open))
                    }
                }
            }
        }
    }

    @Composable
    private fun DepartureLine(context: Context, run: WidgetDeparture, modifier: GlanceModifier) {
        val bulletPx = (BULLET.value * context.resources.displayMetrics.density).toInt()
        Row(modifier.fillMaxWidth().height(ROW_HEIGHT), verticalAlignment = Alignment.CenterVertically) {
            Image(
                ImageProvider(lineBulletBitmap(context, run.line, run.color, run.textColor, bulletPx)),
                contentDescription = run.line,
                modifier = GlanceModifier.size(BULLET),
            )
            Spacer(GlanceModifier.width(8.dp))
            Text(
                run.headsign,
                style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 14.sp),
                maxLines = 1,
                modifier = GlanceModifier.defaultWeight(),
            )
            Spacer(GlanceModifier.width(8.dp))
            Text(
                DateFormat.getTimeFormat(context).format(Date(run.atMs)),
                style = TextStyle(
                    color = if (run.realtime) GlanceTheme.colors.primary else GlanceTheme.colors.onSurfaceVariant,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                ),
                maxLines = 1,
            )
        }
    }

    companion object {
        private val SMALL = DpSize(110.dp, 110.dp)
        private val WIDE = DpSize(250.dp, 110.dp)
        private val TALL = DpSize(250.dp, 180.dp)
        private val BULLET = 22.dp
        private val ROW_HEIGHT = 28.dp

        /** Unconfigured, a widget shows the first saved place that isn't a frequent, else the first frequent. */
        fun defaultPlace(places: List<SnapshotPlace>): SnapshotPlace? = places.firstOrNull { it.frequentType == null } ?: places.firstOrNull()
    }
}

class RefreshDepartures : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        WidgetRefreshWorker.refreshNow(context)
    }
}

class DeparturesWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = DeparturesWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        startRefreshing(context)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        context.container.widgetStore.forget(appWidgetIds)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        startRefreshing(context)
    }
}
