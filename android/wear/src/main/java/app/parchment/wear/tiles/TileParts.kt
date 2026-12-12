package app.parchment.wear.tiles

import android.content.Context
import android.graphics.Bitmap
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.ModifiersBuilders.Clickable
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.protolayout.expression.DynamicBuilders.DynamicInstant
import androidx.wear.protolayout.expression.DynamicBuilders.DynamicString
import androidx.wear.protolayout.modifiers.clickable
import androidx.wear.protolayout.types.LayoutString
import androidx.wear.protolayout.TypeBuilders.StringLayoutConstraint
import app.parchment.wear.MainActivity
import java.io.ByteArrayOutputStream
import java.time.Instant

/** Opens the watch app at [open] (a `MainActivity.OPEN_*` destination). */
fun openApp(context: Context, open: String, id: String = open): Clickable = clickable(
    action = ActionBuilders.LaunchAction.Builder().setAndroidActivity(
        ActionBuilders.AndroidActivity.Builder()
            .setPackageName(context.packageName)
            .setClassName(MainActivity::class.java.name)
            .addKeyToExtraMapping(MainActivity.EXTRA_OPEN, ActionBuilders.AndroidStringExtra.Builder().setValue(open).build())
            .build(),
    ).build(),
    id = id,
)

/** Minutes until [atMs] counted by the tile renderer itself, so the tile ticks without an update (31g *Timing*). */
fun minutesUntil(atMs: Long, nowMs: Long, minutes: String): LayoutString {
    val fallback = "${((atMs - nowMs) / 60_000).coerceAtLeast(0)} $minutes"
    val dynamic = DynamicInstant.platformTimeWithSecondsPrecision()
        .durationUntil(DynamicInstant.withSecondsPrecision(Instant.ofEpochMilli(atMs)))
        .toIntMinutes()
        .format()
        .concat(DynamicString.constant(" $minutes"))
    return LayoutString(fallback, dynamic, StringLayoutConstraint.Builder("000 $minutes").build())
}

fun drawableResource(resId: Int): ResourceBuilders.ImageResource = ResourceBuilders.ImageResource.Builder()
    .setAndroidResourceByResId(ResourceBuilders.AndroidImageResourceByResId.Builder().setResourceId(resId).build())
    .build()

fun bitmapResource(bitmap: Bitmap): ResourceBuilders.ImageResource {
    val png = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    return ResourceBuilders.ImageResource.Builder().setInlineResource(
        ResourceBuilders.InlineImageResource.Builder().setData(png).setWidthPx(bitmap.width).setHeightPx(bitmap.height)
            .setFormat(ResourceBuilders.IMAGE_FORMAT_UNDEFINED).build(),
    ).build()
}
