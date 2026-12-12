package app.parchment.wear.components.map

import android.os.SystemClock
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.parchment.lib.color.parseCssColor
import app.parchment.lib.map.WorldCamera
import app.parchment.lib.map.PlacedTile
import app.parchment.lib.map.SubRect
import app.parchment.lib.map.TileFill
import app.parchment.lib.map.TilePyramid
import app.parchment.lib.map.Viewport
import app.parchment.lib.map.metresPerPixel
import app.parchment.lib.map.worldOf
import app.parchment.types.Coordinates
import app.parchment.wear.services.location.MapFix
import app.parchment.wear.services.map.LoadedTile
import kotlin.math.roundToInt

/** The system blue of the location dot (31i *Overlays*). */
internal val LocationBlue = Color(0xFF1A73E8)

internal const val FADE_MS = 150L

/** Tiles for this frame (31i *Tile loading* step 2). Returns true while any tile is still fading in. */
internal fun DrawScope.drawTiles(camera: WorldCamera, viewport: Viewport, tile: (app.parchment.lib.map.TileId) -> LoadedTile?, fade: Boolean): Boolean {
    val z = TilePyramid.idealZoom(camera.zoom)
    val now = SystemClock.uptimeMillis()
    var fading = false
    TilePyramid.place(TilePyramid.cover(camera, viewport, z), camera, viewport).forEach { placed ->
        when (val fill = TilePyramid.fill(placed.tile) { tile(it) != null }) {
            is TileFill.Exact -> tile(fill.tile)?.let { fading = drawTile(it, SubRect.FULL, placed, now, fade) || fading }
            is TileFill.Ancestor -> tile(fill.tile)?.let { drawTile(it, fill.crop, placed, now, fade = false) }
            is TileFill.Children -> fill.tiles.forEach { child ->
                val half = placed.size / 2
                val quarter = PlacedTile(child, placed.left + (child.x - 2 * placed.tile.canonical().x) * half, placed.top + (child.y - 2 * placed.tile.y) * half, half)
                tile(child)?.let { drawTile(it, SubRect.FULL, quarter, now, fade = false) }
            }
            TileFill.Background -> Unit
        }
    }
    return fading
}

private fun DrawScope.drawTile(loaded: LoadedTile, crop: SubRect, placed: PlacedTile, now: Long, fade: Boolean): Boolean {
    val image = loaded.image
    val left = placed.left.roundToInt()
    val top = placed.top.roundToInt()
    // Edges from rounded corners on both sides, so neighbouring tiles meet without a seam.
    val width = (placed.left + placed.size).roundToInt() - left
    val height = (placed.top + placed.size).roundToInt() - top
    val alpha = if (fade) ((now - loaded.atMs) / FADE_MS.toFloat()).coerceIn(0f, 1f) else 1f
    drawImage(
        image,
        srcOffset = IntOffset((crop.left * image.width).roundToInt(), (crop.top * image.height).roundToInt()),
        srcSize = IntSize((crop.size * image.width).roundToInt().coerceAtLeast(1), (crop.size * image.height).roundToInt().coerceAtLeast(1)),
        dstOffset = IntOffset(left, top),
        dstSize = IntSize(width, height),
        alpha = alpha,
        filterQuality = FilterQuality.Low,
    )
    return alpha < 1f
}

private fun screenOf(lat: Double, lng: Double, camera: WorldCamera, viewport: Viewport): Offset =
    camera.screenOf(worldOf(lat, lng), viewport).let { Offset(it.x.toFloat(), it.y.toFloat()) }

/** 14e's route style: the accent over a casing in the map's background; the part already walked dimmed. */
internal fun DrawScope.drawRoute(route: List<List<Double>>, camera: WorldCamera, viewport: Viewport, accent: Color, casing: Color, walkedUpTo: Int, outlineOnly: Boolean = false) {
    if (route.size < 2) return
    val points = route.map { screenOf(it[1], it[0], camera, viewport) }
    fun path(from: Int, to: Int) = Path().apply {
        moveTo(points[from].x, points[from].y)
        for (i in from + 1..to) lineTo(points[i].x, points[i].y)
    }
    val line = 5.dp.toPx()
    val edge = 1.5.dp.toPx()
    val whole = path(0, points.lastIndex)
    if (outlineOnly) {
        drawPath(whole, accent, style = Stroke(1f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        return
    }
    drawPath(whole, casing, style = Stroke(line + 2 * edge, cap = StrokeCap.Round, join = StrokeJoin.Round))
    val split = walkedUpTo.coerceIn(0, points.lastIndex)
    if (split > 0) drawPath(path(0, split), accent.copy(alpha = WALKED_ALPHA), style = Stroke(line, cap = StrokeCap.Round, join = StrokeJoin.Round))
    drawPath(path(split, points.lastIndex), accent, style = Stroke(line, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

private const val WALKED_ALPHA = 0.4f

/** Backtrack's recorded path (31n): a dashed line in the accent. */
internal fun DrawScope.drawTrail(trail: List<Coordinates>, camera: WorldCamera, viewport: Viewport, accent: Color, outlineOnly: Boolean = false) {
    if (trail.size < 2) return
    val path = Path().apply {
        trail.map { screenOf(it.lat, it.lng, camera, viewport) }.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) }
    }
    val dash = 6.dp.toPx()
    drawPath(path, accent, style = Stroke(if (outlineOnly) 1f else 3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash))))
}

/** Pins in screen space: an icon on a disc in the accent, a friend's picture, the selected one larger. */
internal fun DrawScope.drawPins(
    pins: List<MapPin>,
    selected: String?,
    camera: WorldCamera,
    viewport: Viewport,
    accent: Color,
    onAccent: Color,
    icon: (MapPin) -> Painter,
    avatar: (MapPin) -> ImageBitmap?,
) {
    pins.sortedBy { it.id == selected }.forEach { pin ->
        val at = screenOf(pin.lat, pin.lng, camera, viewport)
        val diameter = (if (pin.id == selected) PIN_SELECTED_DP else PIN_DP).dp.toPx()
        val radius = diameter / 2
        drawCircle(Color.White, radius + 1.5.dp.toPx(), at)
        val picture = avatar(pin)
        if (picture != null) {
            val clip = Path().apply { addOval(androidx.compose.ui.geometry.Rect(at, radius)) }
            clipPath(clip) {
                drawImage(picture, dstOffset = IntOffset((at.x - radius).roundToInt(), (at.y - radius).roundToInt()), dstSize = IntSize(diameter.roundToInt(), diameter.roundToInt()))
            }
        } else {
            drawCircle(pin.colour?.let(::parseCssColor)?.let { Color(it) } ?: accent, radius, at)
            val glyph = radius * 1.2f
            translate(at.x - glyph / 2, at.y - glyph / 2) {
                with(icon(pin)) { draw(Size(glyph, glyph), colorFilter = ColorFilter.tint(onAccent)) }
            }
        }
    }
}

internal const val PIN_DP = 28
internal const val PIN_SELECTED_DP = 36
internal const val PIN_HIT_DP = 44

/** The user dot: a white-ringed blue dot, a halo when accuracy is worse than 20 m, and a 60° heading cone. */
internal fun DrawScope.drawUserDot(fix: MapFix, camera: WorldCamera, viewport: Viewport, outlineOnly: Boolean = false) {
    val at = screenOf(fix.lat, fix.lng, camera, viewport)
    if (outlineOnly) {
        drawCircle(LocationBlue, 6.dp.toPx(), at, style = Stroke(1.5.dp.toPx()))
        return
    }
    fix.accuracyM?.takeIf { it > HALO_MIN_M }?.let { accuracy ->
        val radius = (accuracy / metresPerPixel(fix.lat, camera.zoom, viewport.tileSizePx)).toFloat()
        drawCircle(LocationBlue.copy(alpha = HALO_ALPHA), radius, at)
    }
    fix.headingDeg?.let { heading ->
        val reach = CONE_DP.dp.toPx()
        rotate(heading, pivot = at) {
            drawArc(
                Brush.radialGradient(listOf(LocationBlue.copy(alpha = CONE_ALPHA), LocationBlue.copy(alpha = 0f)), center = at, radius = reach),
                startAngle = -90f - CONE_DEG / 2, sweepAngle = CONE_DEG, useCenter = true,
                topLeft = Offset(at.x - reach, at.y - reach), size = Size(2 * reach, 2 * reach),
            )
        }
    }
    drawCircle(Color.White, 9.dp.toPx(), at)
    drawCircle(LocationBlue, 6.5.dp.toPx(), at)
}

private const val HALO_MIN_M = 20f
private const val HALO_ALPHA = 0.15f
private const val CONE_DP = 40
private const val CONE_DEG = 60f
private const val CONE_ALPHA = 0.45f
