package app.parchment.wear.complications

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import androidx.wear.watchface.complications.data.ComplicationText
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.CountDownTimeReference
import androidx.wear.watchface.complications.data.LongTextComplicationData
import androidx.wear.watchface.complications.data.MonochromaticImage
import androidx.wear.watchface.complications.data.NoDataComplicationData
import androidx.wear.watchface.complications.data.PlainComplicationText
import androidx.wear.watchface.complications.data.RangedValueComplicationData
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import androidx.wear.watchface.complications.data.SmallImage
import androidx.wear.watchface.complications.data.SmallImageComplicationData
import androidx.wear.watchface.complications.data.SmallImageType
import androidx.wear.watchface.complications.data.TimeDifferenceComplicationText
import androidx.wear.watchface.complications.data.TimeDifferenceStyle
import androidx.wear.watchface.complications.datasource.SuspendingComplicationDataSourceService
import app.parchment.lib.i18n.Translate
import app.parchment.lib.time.formatDurationLong
import app.parchment.lib.widgets.nearbyAt
import app.parchment.lib.widgets.upcomingPlans
import app.parchment.wear.MainActivity
import app.parchment.wear.R
import app.parchment.wear.container
import app.parchment.wear.lib.i18n.translate
import app.parchment.wear.services.glance.GlanceSurfaces
import app.parchment.wear.stores.GlanceData
import java.time.Instant
import java.util.concurrent.TimeUnit

private fun text(value: String): ComplicationText = PlainComplicationText.Builder(value).build()

/** Minutes until [atMs], counted down by the watch face itself (`TimeDifferenceComplicationText`), in [format] (`^1` is the time). */
private fun countdown(atMs: Long, format: String = "^1"): ComplicationText =
    TimeDifferenceComplicationText.Builder(TimeDifferenceStyle.SHORT_WORDS_SINGLE_UNIT, CountDownTimeReference(Instant.ofEpochMilli(atMs)))
        .setMinimumTimeUnit(TimeUnit.MINUTES)
        .setText(format)
        .build()

private fun Context.open(destination: String): PendingIntent = PendingIntent.getActivity(
    this, destination.hashCode(),
    Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN, destination).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
)

private fun Context.glyph(res: Int) = MonochromaticImage.Builder(Icon.createWithResource(this, res)).build()

/** The three complications share the store, the activation bookkeeping and the empty answer. */
abstract class GlanceComplication(private val surface: String) : SuspendingComplicationDataSourceService() {
    protected val t: Translate by lazy { translate() }

    abstract fun build(type: ComplicationType, data: GlanceData, nowMs: Long): ComplicationData?

    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData =
        build(request.complicationType, container.glance.data.value, System.currentTimeMillis()) ?: NoDataComplicationData()

    override fun onComplicationActivated(complicationInstanceId: Int, type: ComplicationType) = GlanceSurfaces.added(this, "$surface-$complicationInstanceId")

    override fun onComplicationDeactivated(complicationInstanceId: Int) = GlanceSurfaces.removed(this, "$surface-$complicationInstanceId")
}

/** Leave by (31g): *6 min* with the line, minutes left out of 60, or the whole line. */
class LeaveByComplicationService : GlanceComplication("leave-by") {
    override fun build(type: ComplicationType, data: GlanceData, nowMs: Long): ComplicationData? {
        val cache = data.leaveBy ?: return null
        val shown = cache.destinations.firstOrNull { it.id == cache.shown } ?: return null
        val plan = upcomingPlans(cache.plans, shown.arriveByMs, nowMs).firstOrNull() ?: return null
        val line = plan.rides.firstOrNull()?.bullet?.label
        val tap = open("${MainActivity.OPEN_ROUTE}/${shown.id}")
        val description = text(t("platform.widget.leaveBy.title") + " · " + shown.name)
        val leaveIn = t("platform.widget.leaveBy.leaveIn", mapOf("duration" to "^1"))
        return when (type) {
            ComplicationType.SHORT_TEXT -> ShortTextComplicationData.Builder(countdown(plan.leaveMs), description)
                .setMonochromaticImage(glyph(R.drawable.ic_transit))
                .apply { line?.let { setTitle(text(it)) } }.setTapAction(tap).build()
            ComplicationType.RANGED_VALUE -> RangedValueComplicationData.Builder(((plan.leaveMs - nowMs) / 60_000f).coerceIn(0f, 60f), 0f, 60f, description)
                .setMonochromaticImage(glyph(R.drawable.ic_transit))
                .setText(countdown(plan.leaveMs)).apply { line?.let { setTitle(text(it)) } }.setTapAction(tap).build()
            ComplicationType.LONG_TEXT -> LongTextComplicationData.Builder(countdown(plan.leaveMs, leaveIn), description)
                .setTitle(text(listOfNotNull(shown.name, line).joinToString(" · "))).setTapAction(tap).build()
            else -> null
        }
    }

    override fun getPreviewData(type: ComplicationType): ComplicationData? {
        val at = System.currentTimeMillis() + 6 * 60_000
        val description = text(t("platform.widget.leaveBy.title"))
        return when (type) {
            ComplicationType.SHORT_TEXT -> ShortTextComplicationData.Builder(countdown(at), description)
                .setMonochromaticImage(glyph(R.drawable.ic_transit)).setTitle(text("6")).build()
            ComplicationType.RANGED_VALUE -> RangedValueComplicationData.Builder(6f, 0f, 60f, description)
                .setMonochromaticImage(glyph(R.drawable.ic_transit)).setText(countdown(at)).setTitle(text("6")).build()
            ComplicationType.LONG_TEXT -> LongTextComplicationData.Builder(countdown(at, t("platform.widget.leaveBy.leaveIn", mapOf("duration" to "^1"))), description).build()
            else -> null
        }
    }
}

/** Directions home (31g): the Home glyph, and the time home when the watch has one. */
class HomeComplicationService : GlanceComplication("home") {
    override fun build(type: ComplicationType, data: GlanceData, nowMs: Long): ComplicationData? {
        val frequents = container.store.context.value?.frequents.orEmpty()
        val home = frequents.firstOrNull { it.kind == "home" } ?: frequents.firstOrNull() ?: return null
        val tap = open("${MainActivity.OPEN_ROUTE}/${home.id}")
        val time = data.times[home.id]?.let { formatDurationLong(it.seconds, t("directions.duration.hoursLong"), t("directions.duration.minutes")) }
        val description = text(listOfNotNull(home.name, time).joinToString(", "))
        return when (type) {
            ComplicationType.SMALL_IMAGE -> SmallImageComplicationData.Builder(SmallImage.Builder(Icon.createWithResource(this, R.drawable.ic_home), SmallImageType.ICON).build(), description)
                .setTapAction(tap).build()
            ComplicationType.SHORT_TEXT -> ShortTextComplicationData.Builder(text(time ?: home.name), description)
                .setMonochromaticImage(glyph(R.drawable.ic_home)).setTapAction(tap).build()
            else -> null
        }
    }

    override fun getPreviewData(type: ComplicationType): ComplicationData? {
        val description = text(t("platform.shortcuts.directionsHome"))
        return when (type) {
            ComplicationType.SMALL_IMAGE -> SmallImageComplicationData.Builder(SmallImage.Builder(Icon.createWithResource(this, R.drawable.ic_home), SmallImageType.ICON).build(), description).build()
            ComplicationType.SHORT_TEXT -> ShortTextComplicationData.Builder(text("23 min"), description).setMonochromaticImage(glyph(R.drawable.ic_home)).build()
            else -> null
        }
    }
}

/** Nearby (31g): *6 · 4 mins · Grand Central*, counted down by the face. */
class NearbyComplicationService : GlanceComplication("nearby") {
    override fun build(type: ComplicationType, data: GlanceData, nowMs: Long): ComplicationData? {
        if (type != ComplicationType.LONG_TEXT) return null
        val station = data.nearby?.let { nearbyAt(nowMs, it.stations) }?.firstOrNull() ?: return null
        val line = station.lines.first()
        val description = text("${line.bullet.label} ${line.headsign} · ${station.name}")
        return LongTextComplicationData.Builder(countdown(line.departuresMs.first(), "${line.bullet.label} · ^1 · ${station.name}"), description)
            .setMonochromaticImage(glyph(R.drawable.ic_transit))
            .setTapAction(open(MainActivity.OPEN_NEARBY))
            .build()
    }

    override fun getPreviewData(type: ComplicationType): ComplicationData? = if (type != ComplicationType.LONG_TEXT) null else
        LongTextComplicationData.Builder(countdown(System.currentTimeMillis() + 4 * 60_000, "6 · ^1 · Grand Central"), text(t("platform.widget.nearby.title")))
            .setMonochromaticImage(glyph(R.drawable.ic_transit)).build()
}
