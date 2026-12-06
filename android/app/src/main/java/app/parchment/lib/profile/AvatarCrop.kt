package app.parchment.lib.profile

import kotlin.math.max
import kotlin.math.min

const val MAX_ZOOM = 4.0
const val MAX_AVATAR_SIDE = 512.0

data class ImageSize(val width: Double, val height: Double)

/** Image placement inside a square viewport, in viewport pixels. */
data class CropState(val x: Double, val y: Double, val zoom: Double)

/** A square of the source image, in image pixels. */
data class SourceRect(val x: Double, val y: Double, val size: Double)

/** The scale at which the image's shorter side exactly fills the viewport. */
fun coverScale(image: ImageSize, viewport: Double) = viewport / min(image.width, image.height)

/** Unlike `coerceIn`, tolerates `lo` a rounding error above `hi`. */
private fun clamp(n: Double, lo: Double, hi: Double) = min(hi, max(lo, n))

/** Keeps the image covering the whole viewport, with zoom within [1, MAX_ZOOM]. */
fun clampCrop(state: CropState, image: ImageSize, viewport: Double): CropState {
    val zoom = state.zoom.coerceIn(1.0, MAX_ZOOM)
    val scale = coverScale(image, viewport) * zoom
    return CropState(
        x = clamp(state.x, viewport - image.width * scale, 0.0),
        y = clamp(state.y, viewport - image.height * scale, 0.0),
        zoom = zoom,
    )
}

/** The image centred and just covering the viewport. */
fun initialCrop(image: ImageSize, viewport: Double): CropState {
    val scale = coverScale(image, viewport)
    return CropState((viewport - image.width * scale) / 2, (viewport - image.height * scale) / 2, 1.0)
}

/** Zooms while keeping the image point under [focusX], [focusY] (viewport pixels) fixed. */
fun zoomAround(state: CropState, zoom: Double, focusX: Double, focusY: Double, image: ImageSize, viewport: Double): CropState {
    val next = zoom.coerceIn(1.0, MAX_ZOOM)
    val ratio = next / state.zoom
    return clampCrop(
        CropState(focusX - (focusX - state.x) * ratio, focusY - (focusY - state.y) * ratio, next),
        image,
        viewport,
    )
}

/** The square of the source image that the viewport shows. */
fun sourceRect(state: CropState, image: ImageSize, viewport: Double): SourceRect {
    val scale = coverScale(image, viewport) * state.zoom
    return SourceRect(-state.x / scale, -state.y / scale, viewport / scale)
}

/** The side of the uploaded square: the crop's own resolution, at most [MAX_AVATAR_SIDE]. */
fun outputSize(sourceSide: Double) = min(MAX_AVATAR_SIDE, sourceSide)
