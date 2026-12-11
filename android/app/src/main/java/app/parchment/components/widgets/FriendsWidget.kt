package app.parchment.components.widgets

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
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
import app.parchment.components.map.themeColorHex
import app.parchment.lib.units.formatDistance
import app.parchment.lib.widgets.FriendRow
import app.parchment.lib.widgets.WidgetFriend
import app.parchment.lib.widgets.friendAgo
import app.parchment.lib.widgets.friendRows
import app.parchment.services.platform.PlatformIntents
import app.parchment.services.system.lastKnownLocation
import app.parchment.stores.UnitSystem
import app.parchment.types.Coordinates

/** Friends (23i): where the friends sharing with the user are, nearest first; tapping one opens their Lookout page. */
class FriendsWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(SMALL, WIDE))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val container = context.container
        val now = System.currentTimeMillis()
        val here = lastKnownLocation(context)?.let { Coordinates(it.latitude, it.longitude) }
        val rows = friendRows(container.widgetStore.cache().friends, here, now)
        val strings = context.strings
        val message = when {
            !container.platformSnapshot.snapshot.value.signedIn -> strings.t("platform.widget.signIn")
            rows.isEmpty() -> strings.t("platform.widget.friends.none")
            else -> null
        }
        provideContent {
            GlanceTheme {
                if (message != null) WidgetMessage(message, openApp(context)) else Content(context, rows, now)
            }
        }
    }

    @Composable
    private fun Content(context: Context, rows: List<FriendRow>, now: Long) {
        Column(GlanceModifier.fillMaxSize().background(GlanceTheme.colors.widgetBackground).cornerRadius(WIDGET_CORNER).padding(horizontal = 14.dp, vertical = 10.dp)) {
            if (LocalSize.current.width < WIDE.width) {
                val row = rows.first()
                Column(GlanceModifier.fillMaxSize().clickable(open(context, row.friend))) {
                    FriendAvatar(context, row.friend, 44)
                    Spacer(GlanceModifier.defaultWeight())
                    Text(row.friend.name, style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 15.sp, fontWeight = FontWeight.Medium), maxLines = 1)
                    row.friend.place?.let { Text(it, style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 13.sp), maxLines = 1) }
                    Text(listOfNotNull(distance(context, row), friendAgo(row.friend.updatedAtMs, now, context.strings)).joinToString(" · "), style = caption(), maxLines = 1)
                }
            } else {
                rows.take(4).forEach { row ->
                    Row(GlanceModifier.fillMaxWidth().padding(vertical = 1.dp).clickable(open(context, row.friend)), verticalAlignment = Alignment.CenterVertically) {
                        FriendAvatar(context, row.friend, 28)
                        Spacer(GlanceModifier.width(10.dp))
                        Column {
                            Text(row.friend.name, style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Medium), maxLines = 1)
                            Text(line(context, row, now), style = caption(), maxLines = 1)
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun caption() = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp)

    private fun open(context: Context, friend: WidgetFriend) = actionStartActivity(PlatformIntents.openPath(context, friend.path))

    private fun distance(context: Context, row: FriendRow) =
        row.meters?.let { formatDistance(it, context.container.appStore.unitSystem.value == UnitSystem.Metric) }

    /** "Downtown · 2 mi · 5m ago", leaving out what isn't known. */
    private fun line(context: Context, row: FriendRow, now: Long): String {
        val ago = friendAgo(row.friend.updatedAtMs, now, context.strings)
        val distance = distance(context, row)
        val place = row.friend.place
        return if (place != null && distance != null) context.strings.t("platform.widget.friends.fresh", mapOf("place" to place, "distance" to distance, "ago" to ago))
        else listOfNotNull(place, distance, ago).joinToString(" · ")
    }

    companion object {
        private val SMALL = DpSize(110.dp, 110.dp)
        private val WIDE = DpSize(250.dp, 110.dp)
    }
}

/** A friend's picture, else their initials on their people colour. */
@Composable
internal fun FriendAvatar(context: Context, friend: WidgetFriend, size: Int) {
    val picture = friend.avatar?.let { context.container.widgetStore.picture(it) }?.takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) }
    if (picture != null) {
        Image(ImageProvider(picture), contentDescription = friend.name, contentScale = ContentScale.Crop, modifier = GlanceModifier.size(size.dp).cornerRadius((size / 2).dp))
    } else {
        val color = Color(android.graphics.Color.parseColor(themeColorHex(friend.color)))
        Box(GlanceModifier.size(size.dp).cornerRadius((size / 2).dp).background(color), contentAlignment = Alignment.Center) {
            Text(friend.initials, style = TextStyle(color = ColorProvider(Color.White), fontSize = (size * 0.38).sp, fontWeight = FontWeight.Medium))
        }
    }
}

class FriendsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = FriendsWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        startRefreshing(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        startRefreshing(context)
    }
}
