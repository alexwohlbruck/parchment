package app.parchment.components.widgets

import androidx.compose.runtime.collectAsState
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.createBitmap
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import app.parchment.lib.directions.getTravelModeColor
import app.parchment.lib.units.formatDistance
import app.parchment.lib.widgets.WeekMode
import app.parchment.lib.widgets.WeekSummary
import app.parchment.lib.widgets.weekRing
import app.parchment.services.platform.PlatformIntents
import app.parchment.stores.UnitSystem
import java.time.Instant
import java.time.ZoneId
import java.time.format.TextStyle as DayStyle

/** Your week (23i): distance moved this week as a ring against last week's, places and new places, and a strip of days by mode. */
class YourWeekWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(SMALL, WIDE))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val container = context.container
        val week = container.widgetStore.cache().week
        val strings = context.strings
        val message = when {
            !container.platformSnapshot.snapshot.value.signedIn -> strings.t("platform.widget.signIn")
            week == null -> strings.t("platform.widget.week.needsHistory")
            else -> null
        }
        provideContent {
            GlanceTheme {
                if (message != null || week == null) WidgetMessage(message.orEmpty(), openApp(context)) else Content(context, week)
            }
        }
    }

    @Composable
    private fun Content(context: Context, week: WeekSummary) {
        val wide = LocalSize.current.width >= WIDE.width
        Row(
            GlanceModifier.fillMaxSize().background(GlanceTheme.colors.widgetBackground).cornerRadius(WIDGET_CORNER).padding(14.dp)
                .clickable(actionStartActivity(PlatformIntents.openPath(context, "/timeline"))),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(if (wide) GlanceModifier.fillMaxHeight() else GlanceModifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalAlignment = Alignment.CenterVertically) {
                Box(GlanceModifier.size(RING), contentAlignment = Alignment.Center) {
                    Image(ImageProvider(ring(context, weekRing(week))), contentDescription = null, modifier = GlanceModifier.size(RING))
                    Text(
                        formatDistance(week.distance, context.container.appStore.unitSystem.collectAsState().value == UnitSystem.Metric, precision = 0),
                        style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 18.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center),
                        maxLines = 1,
                    )
                }
                Spacer(GlanceModifier.height(6.dp))
                Text(places(context, week), style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp, textAlign = TextAlign.Center), maxLines = 1)
            }
            if (wide) {
                Spacer(GlanceModifier.width(16.dp))
                Column(GlanceModifier.defaultWeight().fillMaxHeight()) {
                    Text(context.strings.t("platform.widget.week.title"), style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 13.sp, fontWeight = FontWeight.Medium))
                    Spacer(GlanceModifier.height(6.dp))
                    Image(ImageProvider(bars(context, week)), contentDescription = null, modifier = GlanceModifier.fillMaxWidth().defaultWeight())
                    Row(GlanceModifier.fillMaxWidth()) {
                        week.days.forEach { day ->
                            Text(
                                Instant.ofEpochMilli(day.startMs).atZone(ZoneId.systemDefault()).dayOfWeek.getDisplayName(DayStyle.NARROW, context.resources.configuration.locales[0]),
                                style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 11.sp, textAlign = TextAlign.Center),
                                modifier = GlanceModifier.defaultWeight(),
                            )
                        }
                    }
                }
            }
        }
    }

    private fun places(context: Context, week: WeekSummary): String {
        val strings = context.strings
        return listOfNotNull(
            strings.t("platform.widget.week.places", mapOf("count" to week.places), count = week.places),
            week.newPlaces.takeIf { it > 0 }?.let { strings.t("platform.widget.week.newPlaces", mapOf("count" to it), count = it) },
        ).joinToString(" · ")
    }

    private fun trackColor(context: Context) =
        context.getColor(if (context.resources.configuration.isNightModeActive) android.R.color.system_neutral2_700 else android.R.color.system_neutral2_200)

    /** The ring: a track, and the arc of this week against last. */
    private fun ring(context: Context, progress: Float): Bitmap {
        val px = (RING.value * context.resources.displayMetrics.density).toInt()
        val stroke = px * 0.09f
        val bitmap = createBitmap(px, px)
        val canvas = Canvas(bitmap)
        val box = RectF(stroke / 2, stroke / 2, px - stroke / 2, px - stroke / 2)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = stroke; strokeCap = Paint.Cap.ROUND }
        canvas.drawArc(box, 0f, 360f, false, paint.apply { color = trackColor(context) })
        val night = context.resources.configuration.isNightModeActive
        canvas.drawArc(box, -90f, 360f * progress, false, paint.apply { color = context.getColor(if (night) android.R.color.system_accent1_200 else android.R.color.system_accent1_600) })
        return bitmap
    }

    /** A bar a day, stacked by mode in the app's mode colours, scaled to the busiest day. */
    private fun bars(context: Context, week: WeekSummary): Bitmap {
        val density = context.resources.displayMetrics.density
        val width = (200 * density).toInt()
        val height = (90 * density).toInt()
        val bitmap = createBitmap(width, height)
        val canvas = Canvas(bitmap)
        val tallest = maxOf(week.days.maxOf { it.total }, 1.0)
        val slot = width / 7f
        val barWidth = slot * 0.62f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val radius = 3 * density
        week.days.forEachIndexed { i, day ->
            val left = i * slot + (slot - barWidth) / 2
            paint.color = trackColor(context)
            canvas.drawRoundRect(RectF(left, height - 3 * density, left + barWidth, height.toFloat()), radius, radius, paint)
            var bottom = height.toFloat()
            WeekMode.entries.forEach { mode ->
                val meters = day.distances[mode] ?: return@forEach
                val h = maxOf(3 * density, (height * meters / tallest).toFloat())
                paint.color = android.graphics.Color.parseColor(getTravelModeColor(mode.name.lowercase()))
                canvas.drawRoundRect(RectF(left, bottom - h, left + barWidth, bottom), radius, radius, paint)
                bottom -= h + 1.5f * density
            }
        }
        return bitmap
    }

    companion object {
        private val SMALL = DpSize(110.dp, 110.dp)
        private val WIDE = DpSize(250.dp, 110.dp)
        private val RING = 92.dp
    }
}

class YourWeekWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = YourWeekWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        startRefreshing(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        startRefreshing(context)
    }
}
