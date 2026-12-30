package app.parchment.services.transit

import android.content.Context
import android.graphics.Bitmap
import app.parchment.lib.transit.BulletShape
import app.parchment.lib.transit.RouteTypeValue
import app.parchment.services.guidance.GuidanceProgressStyle
import app.parchment.services.guidance.NotificationPalette

/**
 * A notification's large icon: the bullet at `BulletSize.Md`'s height in the system's 48 dp slot, so it sits beside the
 * text rather than over it, with a hairline where its colour would vanish into the card.
 */
fun notificationBullet(
    context: Context,
    name: String,
    color: String?,
    textColor: String?,
    routeType: RouteTypeValue?,
    shape: BulletShape = BulletShape.Circle,
): Bitmap {
    val density = context.resources.displayMetrics.density
    val palette = NotificationPalette(context)
    val outline = palette.outline(palette.parse(color) ?: palette.accent)
    return lineBulletBitmap(context, name, color, textColor, iconPx(density), heightPx(density), outline, GuidanceProgressStyle.vehicleIcon(routeType), shape = shape)
}

/** Whether the large icon can show [name], or only the vehicle in the line's colour. */
fun notificationBulletShowsName(context: Context, name: String): Boolean {
    val density = context.resources.displayMetrics.density
    return bulletNameFits(name, heightPx(density), iconPx(density))
}

private fun iconPx(density: Float) = (48 * density).toInt()
private fun heightPx(density: Float) = (26 * density).toInt()
