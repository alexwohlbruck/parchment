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
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import app.parchment.R
import app.parchment.lib.widgets.LineProblem
import app.parchment.lib.widgets.WatchedLine
import app.parchment.services.platform.PlatformIntents

/** Line status (23i): one calm line while the lines the user rides run normally; the worst problem when one doesn't. */
class LineStatusWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(SHORT, WIDE))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val container = context.container
        val cache = container.widgetStore.cache()
        val strings = context.strings
        val message = when {
            !container.platformSnapshot.snapshot.value.signedIn -> strings.t("platform.widget.signIn")
            cache.lines.isEmpty() -> strings.t("platform.widget.lines.none")
            else -> null
        }
        provideContent {
            GlanceTheme {
                if (message != null) WidgetMessage(message, openApp(context)) else Content(context, cache.lines, cache.problems)
            }
        }
    }

    @Composable
    private fun Content(context: Context, lines: List<WatchedLine>, problems: List<LineProblem>) {
        val wide = LocalSize.current.width >= WIDE.width
        val first = problems.firstOrNull()
        val open = first?.line?.path?.let { actionStartActivity(PlatformIntents.openPath(context, it)) } ?: openApp(context)
        Row(
            GlanceModifier.fillMaxSize().background(GlanceTheme.colors.widgetBackground).cornerRadius(WIDGET_CORNER).padding(horizontal = 16.dp, vertical = 10.dp)
                .clickable(open),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (first == null) {
                Image(
                    ImageProvider(R.drawable.ic_check_circle),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(GlanceTheme.colors.primary),
                    modifier = GlanceModifier.size(22.dp),
                )
                Spacer(GlanceModifier.width(10.dp))
                Text(
                    context.strings.t("platform.widget.lines.normal"),
                    style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = if (wide) 14.sp else 13.sp, fontWeight = FontWeight.Medium),
                    maxLines = 3,
                    modifier = GlanceModifier.defaultWeight(),
                )
                if (wide) {
                    Spacer(GlanceModifier.width(8.dp))
                    BulletRow(context, lines.take(4).map { it.bullet })
                }
            } else {
                BulletRow(context, listOf(first.line.bullet), 24.dp)
                Spacer(GlanceModifier.width(10.dp))
                Column(GlanceModifier.defaultWeight()) {
                    Text(
                        if (wide && first.line.name != first.line.bullet.label) "${first.line.name} · ${first.label}" else first.label,
                        style = TextStyle(color = if (first.severe) GlanceTheme.colors.error else GlanceTheme.colors.tertiary, fontSize = 15.sp, fontWeight = FontWeight.Bold),
                        maxLines = 1,
                    )
                    Text(first.header, style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp), maxLines = if (wide) 1 else 2)
                }
                if (wide && problems.size > 1) {
                    Spacer(GlanceModifier.width(8.dp))
                    BulletRow(context, problems.drop(1).take(2).map { it.line.bullet })
                }
            }
        }
    }

    companion object {
        private val SHORT = DpSize(110.dp, 50.dp)
        private val WIDE = DpSize(250.dp, 50.dp)
    }
}

class LineStatusWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = LineStatusWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        startRefreshing(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        startRefreshing(context)
    }
}
