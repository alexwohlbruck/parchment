package app.parchment.components.widgets

import android.content.Context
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
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.components.FilledButton
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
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
import app.parchment.lib.time.formatDurationLong
import app.parchment.lib.widgets.TripTime
import app.parchment.services.platform.PlatformIntents
import app.parchment.services.system.AppStrings
import app.parchment.types.SelectedMode

/** Trip time (23d): how long to a frequent from the last known location, in the mode last used; tap for directions. */
class TripTimeWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(SHORT, SQUARE))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val container = context.container
        val snapshot = container.platformSnapshot.snapshot.value
        val widgetId = GlanceAppWidgetManager(context).getAppWidgetId(id)
        val place = snapshot.place(container.widgetStore.placeFor(widgetId))?.takeIf { it.frequentType != null } ?: defaultPlace(snapshot.frequents)
        val trip = place?.let { container.widgetStore.cache().trips[it.id] }
        val message = emptyMessage(snapshot, place != null, context.strings)
        provideContent {
            GlanceTheme {
                if (message != null || place == null) WidgetMessage(message.orEmpty(), openApp(context))
                else Content(context, place, trip)
            }
        }
    }

    @Composable
    private fun Content(context: Context, place: SnapshotPlace, trip: TripTime?) {
        val strings = context.strings
        val directions = actionStartActivity(PlatformIntents.directionsTo(context, place))
        val square = LocalSize.current.height >= SQUARE.height
        Column(
            GlanceModifier.fillMaxSize().background(GlanceTheme.colors.widgetBackground).cornerRadius(CORNER).padding(16.dp).clickable(directions),
            verticalAlignment = if (square) Alignment.Top else Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(
                    ImageProvider(modeIcon(trip?.mode)),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(GlanceTheme.colors.primary),
                    modifier = GlanceModifier.size(18.dp),
                )
                Spacer(GlanceModifier.width(6.dp))
                Text(place.label, style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 13.sp), maxLines = 1)
            }
            Spacer(GlanceModifier.height(2.dp))
            Text(
                duration(trip, strings),
                style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = if (square) 28.sp else 22.sp, fontWeight = FontWeight.Medium),
                maxLines = 1,
            )
            if (square) {
                Spacer(GlanceModifier.defaultWeight())
                FilledButton(
                    text = strings.t("directions.title"),
                    onClick = directions,
                    icon = ImageProvider(R.drawable.ic_directions),
                    modifier = GlanceModifier.fillMaxWidth(),
                )
            }
        }
    }

    private fun duration(trip: TripTime?, strings: AppStrings): String =
        trip?.seconds?.let { formatDurationLong(it, strings.t("directions.duration.hoursLong"), strings.t("directions.duration.minutes")) } ?: "–"

    private fun modeIcon(mode: String?) = when (mode) {
        SelectedMode.WALKING -> R.drawable.ic_directions_walk
        SelectedMode.BIKING -> R.drawable.ic_directions_bike
        SelectedMode.TRANSIT -> R.drawable.ic_train
        else -> R.drawable.ic_directions_car
    }

    companion object {
        private val SHORT = DpSize(110.dp, 50.dp)
        private val SQUARE = DpSize(110.dp, 110.dp)
        private val CORNER = 24.dp

        fun defaultPlace(places: List<SnapshotPlace>): SnapshotPlace? = places.firstOrNull { it.frequentType != null }
    }
}

class TripTimeWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TripTimeWidget()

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
