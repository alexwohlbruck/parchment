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
import androidx.glance.text.TextStyle
import app.parchment.R
import app.parchment.lib.platform.SnapshotPlace
import app.parchment.lib.time.formatDurationLong
import app.parchment.lib.widgets.LEAVE_SOON_MS
import app.parchment.lib.widgets.LeaveByCache
import app.parchment.lib.widgets.LeaveByDestination
import app.parchment.lib.widgets.LeaveByKind
import app.parchment.lib.widgets.LeavePlan
import app.parchment.lib.widgets.LeaveByStatus
import app.parchment.lib.widgets.leaveByStatus
import app.parchment.lib.widgets.leaveCountdown
import app.parchment.lib.widgets.upcomingPlans
import app.parchment.services.platform.PlatformIntents
import app.parchment.services.system.AppStrings
import app.parchment.services.widgets.LeaveByRefresh
import app.parchment.services.widgets.WidgetRefreshWorker
import app.parchment.types.SelectedMode
import java.util.Date

/**
 * Leave by (23i): when to leave for where the user most likely heads next, from the last fix. *Leave in 6 min* is redrawn
 * by the refresh job each time its minutes change; the plan opens directions there, and Next moves on to the next likely
 * destination.
 */
class LeaveByWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(SMALL, WIDE))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val container = context.container
        val snapshot = container.platformSnapshot.snapshot.value
        val cache = container.widgetStore.cache().leaveBy
        val destination = cache?.destinations?.let { container.widgetStore.pick(LeaveByRefresh.KIND, it) }
        val strings = context.strings
        val message = when {
            !snapshot.signedIn -> strings.t("platform.widget.signIn")
            snapshot.frequents.isEmpty() && destination == null -> strings.t("platform.widget.noPlaces")
            else -> null
        }
        provideContent {
            GlanceTheme {
                if (message != null || destination == null || cache == null) WidgetMessage(message ?: strings.t("platform.widget.noLocation"), openApp(context))
                else Content(context, destination, cache)
            }
        }
    }

    @Composable
    private fun Content(context: Context, destination: LeaveByDestination, cache: LeaveByCache) {
        val now = System.currentTimeMillis()
        val plans = if (cache.shown == destination.id) upcomingPlans(cache.plans, destination.arriveByMs, now) else emptyList()
        val wide = LocalSize.current.width >= WIDE.width
        val open = destination.path?.takeIf { destination.kind == LeaveByKind.Trip }?.let { actionStartActivity(PlatformIntents.openPath(context, it)) }
            ?: actionStartActivity(
                PlatformIntents.directionsTo(context, SnapshotPlace(destination.id, destination.name, destination.name, destination.lat, destination.lng)),
            )
        Column(
            GlanceModifier.fillMaxSize().background(GlanceTheme.colors.widgetBackground).cornerRadius(WIDGET_CORNER).padding(16.dp).clickable(open),
        ) {
            Header(context, destination, more = cache.destinations.size > 1)
            Row(GlanceModifier.fillMaxWidth().defaultWeight()) {
                Column(if (wide) GlanceModifier.width(LEFT_COLUMN).fillMaxHeight() else GlanceModifier.defaultWeight().fillMaxHeight()) {
                    Spacer(GlanceModifier.defaultWeight())
                    val plan = plans.firstOrNull()
                    when {
                        !cache.located -> Caption(context.strings.t("platform.widget.noLocation"), maxLines = 3)
                        plan == null -> Caption(context.strings.t("directions.noRoutes"))
                        else -> {
                            Headline(context, plan, destination, now)
                            Spacer(GlanceModifier.height(6.dp))
                            if (wide) Caption(arrive(context, plan)) else PlanLine(context, plan)
                        }
                    }
                }
                if (wide && plans.isNotEmpty()) {
                    Spacer(GlanceModifier.width(12.dp))
                    Options(context, plans, GlanceModifier.defaultWeight().fillMaxHeight())
                }
            }
        }
    }

    @Composable
    private fun Header(context: Context, destination: LeaveByDestination, more: Boolean) {
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(
                GlanceModifier.size(28.dp).background(GlanceTheme.colors.primaryContainer).cornerRadius(14.dp),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    ImageProvider(icon(destination.kind)),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(GlanceTheme.colors.onPrimaryContainer),
                    modifier = GlanceModifier.size(16.dp),
                )
            }
            Spacer(GlanceModifier.width(8.dp))
            Text(
                destination.name,
                style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Medium),
                maxLines = 1,
                modifier = GlanceModifier.defaultWeight(),
            )
            if (more) {
                CircleIconButton(
                    imageProvider = ImageProvider(R.drawable.ic_arrow_forward),
                    contentDescription = context.strings.t("platform.widget.next"),
                    onClick = actionRunCallback<NextLeaveBy>(),
                    backgroundColor = null,
                    contentColor = GlanceTheme.colors.onSurfaceVariant,
                    modifier = GlanceModifier.size(28.dp),
                )
            }
        }
    }

    @Composable
    private fun Headline(context: Context, plan: LeavePlan, destination: LeaveByDestination, now: Long) {
        val strings = context.strings
        if (plan.rides.isEmpty()) {
            Caption(strings.t(modeKey(plan.mode)))
            Text(duration(strings, plan.durationMs), style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 32.sp, fontWeight = FontWeight.Medium), maxLines = 1)
            return
        }
        when (val status = leaveByStatus(plan, destination.arriveByMs, now)) {
            is LeaveByStatus.LeaveIn -> {
                val soon = status.leaveMs - now <= LEAVE_SOON_MS
                val (before, after) = around(strings.t("platform.widget.leaveBy.leaveIn", mapOf("duration" to MARK)))
                if (before.isNotEmpty()) Caption(before, accent = soon)
                Text(
                    duration(strings, leaveCountdown(status.leaveMs, now).minutes * 60_000L),
                    style = TextStyle(color = if (soon) GlanceTheme.colors.primary else GlanceTheme.colors.onSurface, fontSize = 32.sp, fontWeight = FontWeight.Medium),
                    maxLines = 1,
                )
                if (after.isNotEmpty()) Caption(after)
            }
            is LeaveByStatus.Late -> Text(
                strings.t("platform.widget.leaveBy.late", mapOf("duration" to duration(strings, status.minutes * 60_000L))),
                style = TextStyle(color = GlanceTheme.colors.error, fontSize = 20.sp, fontWeight = FontWeight.Medium),
                maxLines = 2,
            )
            else -> Text(
                strings.t("platform.widget.leaveBy.leaveNow"),
                style = TextStyle(color = GlanceTheme.colors.primary, fontSize = 28.sp, fontWeight = FontWeight.Medium),
                maxLines = 1,
            )
        }
    }

    @Composable
    private fun PlanLine(context: Context, plan: LeavePlan) {
        plan.rides.firstOrNull()?.let { ride ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                BulletRow(context, plan.rides.take(3).map { it.bullet })
                Spacer(GlanceModifier.width(6.dp))
                Text(time(context, ride.departsMs), style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 13.sp, fontWeight = FontWeight.Medium), maxLines = 1)
            }
            Spacer(GlanceModifier.height(2.dp))
        }
        Caption(arrive(context, plan))
    }

    /** Each way to go: its lines, when it leaves and arrives, the first with where it boards. */
    @Composable
    private fun Options(context: Context, plans: List<LeavePlan>, modifier: GlanceModifier) {
        Column(modifier, verticalAlignment = Alignment.Bottom) {
            plans.take(3).forEachIndexed { i, option ->
                if (i > 0) Spacer(GlanceModifier.height(8.dp))
                val depart = time(context, option.rides.firstOrNull()?.departsMs ?: option.leaveMs)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BulletRow(context, option.rides.take(2).map { it.bullet })
                    Spacer(GlanceModifier.width(6.dp))
                    Text(
                        if (i == 0) "$depart → ${time(context, option.arriveMs)}"
                        else context.strings.t("platform.widget.leaveBy.or", mapOf("depart" to depart, "arrive" to time(context, option.arriveMs))),
                        style = TextStyle(
                            color = if (i == 0) GlanceTheme.colors.onSurface else GlanceTheme.colors.onSurfaceVariant,
                            fontSize = if (i == 0) 13.sp else 12.sp,
                            fontWeight = if (i == 0) FontWeight.Medium else FontWeight.Normal,
                        ),
                        maxLines = 1,
                    )
                }
                if (i == 0) option.rides.firstOrNull()?.from?.let { Caption(it) }
            }
        }
    }

    @Composable
    private fun Caption(text: String, accent: Boolean = false, maxLines: Int = 1) {
        Text(
            text,
            style = TextStyle(color = if (accent) GlanceTheme.colors.primary else GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp),
            maxLines = maxLines,
        )
    }

    private fun arrive(context: Context, plan: LeavePlan) = context.strings.t("platform.widget.leaveBy.arrive", mapOf("time" to time(context, plan.arriveMs)))

    private fun time(context: Context, ms: Long): String = DateFormat.getTimeFormat(context).format(Date(ms))

    private fun duration(strings: AppStrings, ms: Long) =
        formatDurationLong(ms / 1000.0, strings.t("directions.duration.hoursLong"), strings.t("directions.duration.minutes"))

    private fun around(text: String): Pair<String, String> = text.split(MARK).let { it[0].trim() to it.drop(1).joinToString("").trim() }

    private fun modeKey(mode: String) = when (mode) {
        SelectedMode.WALKING -> "directions.modes.walking"
        SelectedMode.BIKING, "cycling" -> "directions.modes.cycling"
        else -> "directions.modes.driving"
    }

    private fun icon(kind: LeaveByKind) = when (kind) {
        LeaveByKind.Home -> R.drawable.ic_home
        LeaveByKind.Work -> R.drawable.ic_work
        LeaveByKind.School -> R.drawable.ic_school
        LeaveByKind.Trip -> R.drawable.ic_route
        else -> R.drawable.ic_star
    }

    companion object {
        private val SMALL = DpSize(110.dp, 110.dp)
        private val WIDE = DpSize(250.dp, 110.dp)
        private val LEFT_COLUMN = 132.dp
        private const val MARK = "\u0001"
    }
}

class NextLeaveBy : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        context.container.widgetStore.advance(LeaveByRefresh.KIND)
        LeaveByWidget().updateAll(context)
        WidgetRefreshWorker.refreshNow(context)
    }
}

class LeaveByWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = LeaveByWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        startRefreshing(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        startRefreshing(context)
    }
}
