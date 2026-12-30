package app.parchment.lib.map

import app.parchment.types.Coordinates
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sinh
import kotlin.math.tan

/** Web Mercator in world units: the whole map is [0, 1) on both axes, x east and y south. */
data class WorldPoint(val x: Double, val y: Double)

const val MAX_MERCATOR_LAT = 85.05112878

fun worldOf(lat: Double, lng: Double): WorldPoint {
    val phi = Math.toRadians(lat.coerceIn(-MAX_MERCATOR_LAT, MAX_MERCATOR_LAT))
    return WorldPoint((lng + 180.0) / 360.0, (1.0 - ln(tan(phi) + 1.0 / kotlin.math.cos(phi)) / PI) / 2.0)
}

fun coordinatesOf(point: WorldPoint): Coordinates =
    Coordinates(Math.toDegrees(atan(sinh(PI * (1.0 - 2.0 * point.y)))), point.x.wrapUnit() * 360.0 - 180.0)

private fun Double.wrapUnit(): Double = this - floor(this)

/** A screen offset in pixels from the top-left of the viewport. */
data class ScreenPoint(val x: Double, val y: Double)

data class Viewport(val widthPx: Double, val heightPx: Double, val tileSizePx: Double)

/**
 * The camera: a world-unit centre and a fractional zoom. Doubles throughout: a float centre is off by pixels at z18.
 * At zoom z a tile spans `tileSizePx × 2^(zoom − z)` pixels.
 */
data class WorldCamera(val x: Double, val y: Double, val zoom: Double) {
    fun worldScale(viewport: Viewport): Double = viewport.tileSizePx * 2.0.pow(zoom)

    fun screenOf(point: WorldPoint, viewport: Viewport): ScreenPoint {
        val scale = worldScale(viewport)
        return ScreenPoint((nearestCopy(point.x) - x) * scale + viewport.widthPx / 2, (point.y - y) * scale + viewport.heightPx / 2)
    }

    fun worldAt(screen: ScreenPoint, viewport: Viewport): WorldPoint {
        val scale = worldScale(viewport)
        return WorldPoint(x + (screen.x - viewport.widthPx / 2) / scale, y + (screen.y - viewport.heightPx / 2) / scale)
    }

    /** Moves the map with a finger: content follows by [dx], [dy] pixels, so the centre moves the other way. */
    fun panned(dx: Double, dy: Double, viewport: Viewport, range: ZoomRange = ZoomRange.DEFAULT): WorldCamera {
        val scale = worldScale(viewport)
        return copy(x = x - dx / scale, y = y - dy / scale).clamped(range)
    }

    /** Zooms to [target] keeping the world point under [anchor] fixed on screen. */
    fun zoomedAbout(target: Double, anchor: ScreenPoint, viewport: Viewport, range: ZoomRange = ZoomRange.DEFAULT): WorldCamera {
        val z = target.coerceIn(range.min, range.max)
        val pinned = worldAt(anchor, viewport)
        val scale = viewport.tileSizePx * 2.0.pow(z)
        return WorldCamera(pinned.x - (anchor.x - viewport.widthPx / 2) / scale, pinned.y - (anchor.y - viewport.heightPx / 2) / scale, z).clamped(range)
    }

    /** Wraps x around the antimeridian and keeps y inside the map. */
    fun clamped(range: ZoomRange = ZoomRange.DEFAULT): WorldCamera = WorldCamera(x.wrapUnit(), y.coerceIn(0.0, 1.0), zoom.coerceIn(range.min, range.max))

    /** The copy of [px] across the antimeridian nearest this camera, so a point just over it draws beside us. */
    private fun nearestCopy(px: Double): Double = px + Math.round(x - px).toDouble()

    companion object {
        fun centredOn(lat: Double, lng: Double, zoom: Double): WorldCamera = worldOf(lat, lng).let { WorldCamera(it.x, it.y, zoom) }
    }
}

data class ZoomRange(val min: Double, val max: Double) {
    companion object {
        val DEFAULT = ZoomRange(2.0, 18.0)
    }
}

/** The camera that fits every point inside the viewport less [paddingPx] on each side, no closer than [maxZoom]. */
fun fitCamera(points: List<Coordinates>, viewport: Viewport, paddingPx: Double, maxZoom: Double = 16.0, range: ZoomRange = ZoomRange.DEFAULT): WorldCamera? {
    if (points.isEmpty()) return null
    val world = points.map { worldOf(it.lat, it.lng) }
    val minX = world.minOf { it.x }
    val maxX = world.maxOf { it.x }
    val minY = world.minOf { it.y }
    val maxY = world.maxOf { it.y }
    val spanX = max(maxX - minX, 1e-12)
    val spanY = max(maxY - minY, 1e-12)
    val zx = log2((viewport.widthPx - 2 * paddingPx).coerceAtLeast(1.0) / (spanX * viewport.tileSizePx))
    val zy = log2((viewport.heightPx - 2 * paddingPx).coerceAtLeast(1.0) / (spanY * viewport.tileSizePx))
    return WorldCamera((minX + maxX) / 2, (minY + maxY) / 2, min(min(zx, zy), maxZoom)).clamped(range)
}

/** Metres per pixel at a latitude and zoom, for the accuracy halo. */
fun metresPerPixel(lat: Double, zoom: Double, tileSizePx: Double): Double =
    EARTH_CIRCUMFERENCE_M * kotlin.math.cos(Math.toRadians(lat)) / (tileSizePx * 2.0.pow(zoom))

private const val EARTH_CIRCUMFERENCE_M = 40_075_016.686

/** What a screen reader calls a zoom (31i *Accessibility*). */
enum class ZoomWord { Street, Neighbourhood, City, Region }

fun zoomWord(zoom: Double): ZoomWord = when {
    zoom >= 15.5 -> ZoomWord.Street
    zoom >= 12.5 -> ZoomWord.Neighbourhood
    zoom >= 9.5 -> ZoomWord.City
    else -> ZoomWord.Region
}
