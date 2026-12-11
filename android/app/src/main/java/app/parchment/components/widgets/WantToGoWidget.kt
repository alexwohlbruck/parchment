package app.parchment.components.widgets

import android.content.Context
import android.graphics.BitmapFactory
import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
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
import androidx.glance.action.ActionParameters
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.components.CircleIconButton
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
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
import androidx.glance.unit.ColorProvider
import app.parchment.R
import app.parchment.lib.time.formatDurationLong
import app.parchment.lib.widgets.WantToGoPick
import app.parchment.lib.widgets.wantToGoPicks
import app.parchment.services.platform.PlatformIntents
import app.parchment.services.system.lastKnownLocation
import app.parchment.types.Coordinates
import java.util.Date

/** Want to go (23i): saved places from the list of places to try that are open now and close by; Next moves on. */
class WantToGoWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(SMALL, WIDE, LARGE))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val container = context.container
        val now = System.currentTimeMillis()
        val here = lastKnownLocation(context)?.let { Coordinates(it.latitude, it.longitude) }
        val picks = wantToGoPicks(container.widgetStore.cache().wantToGo, here, now).let { all ->
            if (all.isEmpty()) all else container.widgetStore.offset(KIND).let { o -> all.drop(o % all.size) + all.take(o % all.size) }
        }
        val strings = context.strings
        val message = when {
            !container.platformSnapshot.snapshot.value.signedIn -> strings.t("platform.widget.signIn")
            picks.isEmpty() -> strings.t("platform.widget.wantToGo.none")
            else -> null
        }
        provideContent {
            GlanceTheme {
                if (message != null) WidgetMessage(message, openApp(context)) else Content(context, picks)
            }
        }
    }

    @Composable
    private fun Content(context: Context, picks: List<WantToGoPick>) {
        val size = LocalSize.current
        val more = picks.size > 1
        when {
            size.width < WIDE.width -> Hero(context, picks.first(), more)
            size.height >= LARGE.height -> Column(GlanceModifier.fillMaxSize().background(GlanceTheme.colors.widgetBackground).cornerRadius(WIDGET_CORNER)) {
                Box(GlanceModifier.fillMaxWidth().defaultWeight()) { Hero(context, picks.first(), more) }
                Column(GlanceModifier.fillMaxWidth().padding(14.dp)) { picks.drop(1).take(3).forEach { Row(context, it) } }
            }
            else -> Column(GlanceModifier.fillMaxSize().background(GlanceTheme.colors.widgetBackground).cornerRadius(WIDGET_CORNER).padding(14.dp)) {
                picks.take(3).forEachIndexed { i, pick -> Row(context, pick, next = i == 0 && more) }
            }
        }
    }

    /** The place's photo filling the widget, its name and when it closes over a scrim. */
    @Composable
    private fun Hero(context: Context, pick: WantToGoPick, more: Boolean) {
        val photo = photo(context, pick)
        Box(GlanceModifier.fillMaxSize().cornerRadius(WIDGET_CORNER).background(GlanceTheme.colors.primaryContainer).clickable(open(context, pick))) {
            photo?.let { Image(ImageProvider(it), contentDescription = null, contentScale = ContentScale.Crop, modifier = GlanceModifier.fillMaxSize()) }
            Image(ImageProvider(R.drawable.widget_scrim), contentDescription = null, contentScale = ContentScale.FillBounds, modifier = GlanceModifier.fillMaxSize())
            Column(GlanceModifier.fillMaxSize().padding(14.dp)) {
                Row(GlanceModifier.fillMaxWidth()) {
                    Spacer(GlanceModifier.defaultWeight())
                    if (more) Next(context, ColorProvider(Color.White))
                }
                Spacer(GlanceModifier.defaultWeight())
                Text(pick.place.name, style = TextStyle(color = ColorProvider(Color.White), fontSize = 17.sp, fontWeight = FontWeight.Bold), maxLines = 2)
                details(context, pick).forEach { line ->
                    Text(line, style = TextStyle(color = ColorProvider(Color.White.copy(alpha = 0.9f)), fontSize = 12.sp), maxLines = 1)
                }
            }
        }
    }

    @Composable
    private fun Row(context: Context, pick: WantToGoPick, next: Boolean = false) {
        Row(GlanceModifier.fillMaxWidth().padding(vertical = 4.dp).clickable(open(context, pick)), verticalAlignment = Alignment.CenterVertically) {
            val photo = photo(context, pick)
            if (photo != null) {
                Image(ImageProvider(photo), contentDescription = null, contentScale = ContentScale.Crop, modifier = GlanceModifier.size(36.dp).cornerRadius(8.dp))
            } else {
                Box(GlanceModifier.size(36.dp).cornerRadius(8.dp).background(GlanceTheme.colors.primaryContainer), contentAlignment = Alignment.Center) {
                    Image(ImageProvider(R.drawable.ic_star), contentDescription = null, colorFilter = ColorFilter.tint(GlanceTheme.colors.onPrimaryContainer), modifier = GlanceModifier.size(18.dp))
                }
            }
            Spacer(GlanceModifier.width(10.dp))
            Column(GlanceModifier.defaultWeight()) {
                Text(pick.place.name, style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Medium), maxLines = 1)
                Text(details(context, pick).joinToString(" · "), style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp), maxLines = 1)
            }
            if (next) Next(context, GlanceTheme.colors.onSurfaceVariant)
        }
    }

    @Composable
    private fun Next(context: Context, color: ColorProvider) {
        CircleIconButton(
            imageProvider = ImageProvider(R.drawable.ic_arrow_forward),
            contentDescription = context.strings.t("platform.widget.next"),
            onClick = actionRunCallback<NextWantToGo>(),
            backgroundColor = null,
            contentColor = color,
            modifier = GlanceModifier.size(28.dp),
        )
    }

    private fun open(context: Context, pick: WantToGoPick) = actionStartActivity(PlatformIntents.openPath(context, pick.place.path))

    private fun photo(context: Context, pick: WantToGoPick) =
        pick.place.photo?.let { context.container.widgetStore.picture(it) }?.takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) }

    /** "Open until 10 PM" and "12 min walk", each when known. */
    private fun details(context: Context, pick: WantToGoPick): List<String> {
        val strings = context.strings
        return listOfNotNull(
            pick.closesMs?.let { strings.t("platform.widget.wantToGo.openUntil", mapOf("time" to DateFormat.getTimeFormat(context).format(Date(it)))) },
            pick.walkSeconds?.let {
                strings.t("platform.widget.wantToGo.walk", mapOf("duration" to formatDurationLong(maxOf(60.0, it), strings.t("directions.duration.hoursLong"), strings.t("directions.duration.minutes"))))
            },
        )
    }

    companion object {
        const val KIND = "want-to-go"
        private val SMALL = DpSize(110.dp, 110.dp)
        private val WIDE = DpSize(250.dp, 110.dp)
        private val LARGE = DpSize(250.dp, 280.dp)
    }
}

class NextWantToGo : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        context.container.widgetStore.advance(WantToGoWidget.KIND)
        WantToGoWidget().updateAll(context)
    }
}

class WantToGoWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = WantToGoWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        startRefreshing(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        startRefreshing(context)
    }
}
