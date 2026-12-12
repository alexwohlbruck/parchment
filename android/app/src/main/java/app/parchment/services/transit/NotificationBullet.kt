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
    return lineBulletBitmap(context, name, color, textColor, (48 * density).toInt(), (26 * density).toInt(), outline, GuidanceProgressStyle.vehicleIcon(routeType), shape = shape)
}
