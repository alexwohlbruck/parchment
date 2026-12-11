package app.parchment.components.widgets

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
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
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Box
import androidx.glance.layout.ContentScale
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.core.graphics.createBitmap
import app.parchment.components.map.themeColorHex
import app.parchment.lib.time.formatDurationLong
import app.parchment.lib.widgets.MapSnapshotInfo
import app.parchment.lib.widgets.WidgetFriend
import app.parchment.lib.widgets.friendAwaySeconds
import app.parchment.lib.widgets.friendRows
import app.parchment.lib.widgets.mapSnapshotKey
import app.parchment.services.platform.PlatformIntents
import app.parchment.services.system.lastKnownLocation
import app.parchment.types.Coordinates

/**
 * Around you (23i): the app's snapshot of the user's own basemap around them, with friends sharing with them, saved places
 * and the position dot drawn onto it here, as Glance can't place views freely. Tapping opens the map.
 */
class AroundYouWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(SMALL, WIDE, LARGE))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val container = context.container
        val cache = container.widgetStore.cache()
        val snapshot = container.platformSnapshot.snapshot.value
        val here = lastKnownLocation(context)?.let { Coordinates(it.latitude, it.longitude) }
        val dark = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        val now = System.currentTimeMillis()
        provideContent {
            GlanceTheme {
                val family = when {
                    LocalSize.current.width < WIDE.width -> "small"
                    LocalSize.current.height >= LARGE.height -> "large"
                    else -> "medium"
                }
                val map = cache.maps[mapSnapshotKey(family, dark)]
                val drawn = map?.let { draw(context, it, cache.friends, snapshot.places.map { p -> Coordinates(p.lat, p.lng) }, here, now) }
                when {
                    !snapshot.signedIn -> WidgetMessage(context.strings.t("platform.widget.signIn"), openApp(context))
                    map == null || drawn == null -> WidgetMessage(context.strings.t("platform.widget.around.noMap"), openApp(context))
                    else -> Content(context, drawn, caption(context, cache.friends, here ?: map.frame.center, now))
                }
            }
        }
    }

    @Composable
    private fun Content(context: Context, map: Bitmap, caption: String?) {
        Box(GlanceModifier.fillMaxSize().cornerRadius(WIDGET_CORNER).clickable(actionStartActivity(PlatformIntents.openPath(context, "/")))) {
            Image(ImageProvider(map), contentDescription = null, contentScale = ContentScale.Crop, modifier = GlanceModifier.fillMaxSize())
            caption?.let {
                Box(GlanceModifier.padding(10.dp)) {
                    Text(
                        it,
                        style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 12.sp, fontWeight = FontWeight.Medium),
                        maxLines = 1,
                        modifier = GlanceModifier.background(GlanceTheme.colors.surface).cornerRadius(12.dp).padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
        }
    }

    /** "Sam is 6 min away" about the nearest friend. */
    private fun caption(context: Context, friends: List<WidgetFriend>, here: Coordinates, now: Long): String? {
        val nearest = friendRows(friends, here, now).firstOrNull() ?: return null
        val strings = context.strings
        val away = formatDurationLong(friendAwaySeconds(nearest.meters ?: return null), strings.t("directions.duration.hoursLong"), strings.t("directions.duration.minutes"))
        return strings.t("platform.widget.around.friendAway", mapOf("name" to nearest.friend.name.substringBefore(' '), "duration" to away))
    }

    /** The snapshot with saved places, the user and friends drawn where they fall on it. */
    private fun draw(context: Context, map: MapSnapshotInfo, friends: List<WidgetFriend>, places: List<Coordinates>, here: Coordinates?, now: Long): Bitmap? {
        val base = context.container.widgetStore.picture(map.file).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) } ?: return null
        val bitmap = base.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(bitmap)
        val unit = bitmap.width / map.frame.width.toFloat()
        val at = { point: Coordinates -> map.frame.position(point).let { (x, y) -> x.toFloat() * bitmap.width to y.toFloat() * bitmap.height } }
        val white = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE }
        val dot = { point: Coordinates, radius: Float, color: Int ->
            val (x, y) = at(point)
            canvas.drawCircle(x, y, radius * unit + 2 * unit, white)
            canvas.drawCircle(x, y, radius * unit, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color })
        }
        places.filter { map.frame.contains(it) }.forEach { dot(it, 4f, context.getColor(android.R.color.system_accent1_600)) }
        here?.takeIf { map.frame.contains(it, 0.0) }?.let { dot(it, 6f, 0xFF1A73E8.toInt()) }
        friendRows(friends, here ?: map.frame.center, now).map { it.friend }.filter { map.frame.contains(it.coordinates, 0.0) }.take(5).forEach { friend ->
            val (rawX, rawY) = at(friend.coordinates)
            val radius = 15 * unit
            val x = rawX.coerceIn(radius + 2 * unit, bitmap.width - radius - 2 * unit)
            val y = rawY.coerceIn(radius + 2 * unit, bitmap.height - radius - 2 * unit)
            canvas.drawCircle(x, y, radius + 2 * unit, white)
            avatar(context, friend, (2 * radius).toInt())?.let { canvas.drawBitmap(it, x - radius, y - radius, null) }
        }
        return bitmap
    }

    /** The friend's picture in a circle, else their initials on their colour. */
    private fun avatar(context: Context, friend: WidgetFriend, size: Int): Bitmap? {
        val out = createBitmap(size, size)
        val canvas = Canvas(out)
        val picture = friend.avatar?.let { context.container.widgetStore.picture(it) }?.takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) }
        if (picture != null) {
            val scaled = Bitmap.createScaledBitmap(picture, size, size, true)
            canvas.drawCircle(size / 2f, size / 2f, size / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = BitmapShader(scaled, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) })
        } else {
            canvas.drawCircle(size / 2f, size / 2f, size / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.parseColor(themeColorHex(friend.color)) })
            val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.WHITE
                textAlign = Paint.Align.CENTER
                textSize = size * 0.38f
                typeface = Typeface.create(Typeface.DEFAULT, 600, false)
            }
            canvas.drawText(friend.initials, size / 2f, size / 2f - (ink.descent() + ink.ascent()) / 2, ink)
        }
        return out
    }

    companion object {
        private val SMALL = DpSize(110.dp, 110.dp)
        private val WIDE = DpSize(250.dp, 110.dp)
        private val LARGE = DpSize(250.dp, 280.dp)
    }
}

class AroundYouWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = AroundYouWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        startRefreshing(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        startRefreshing(context)
    }
}
