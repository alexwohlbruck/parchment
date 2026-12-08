package app.parchment.components.map.streetview

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Rect
import app.parchment.components.map.streetview.panorama.PanoramaLayer
import app.parchment.components.map.streetview.panorama.PanoramaRenderer
import app.parchment.lib.streetview.CameraModel
import app.parchment.lib.streetview.CameraType
import app.parchment.lib.streetview.Pegman
import app.parchment.lib.streetview.Rotation
import app.parchment.lib.streetview.StreetNeighbour
import app.parchment.lib.streetview.StreetView
import app.parchment.lib.streetview.clampView
import app.parchment.lib.streetview.headingPitch
import app.parchment.lib.streetview.horizontalFov
import app.parchment.lib.streetview.verticalFov
import app.parchment.lib.streetview.Vec3
import app.parchment.types.Coordinates
import app.parchment.types.StreetImage

/** The card street view opens from: its frame and the image already showing in it. */
class StreetOrigin(val bounds: Rect, val thumbUrl: String)

/** Why the large view shows an empty state. */
enum class StreetFailure { Unavailable, Offline }

/** An image ready to draw: its metadata, camera model, rotation and the heading it was captured facing. */
class LoadedImage(val image: StreetImage, val position: Coordinates) {
    val model = CameraModel(
        CameraType.of(image.cameraType),
        image.cameraParameters?.getOrNull(0) ?: 0.5,
        image.cameraParameters?.getOrNull(1) ?: 0.0,
        image.cameraParameters?.getOrNull(2) ?: 0.0,
        image.width ?: 2,
        image.height ?: 1,
    )
    val rotation: Rotation = image.computedRotation?.takeIf { it.size == 3 }?.let(Rotation::angleAxis) ?: Rotation.compass(image.heading)

    /** Where the camera's forward axis points in the world. */
    val ownHeading: Double = headingPitch(rotation.inverse(Vec3(0.0, 0.0, 1.0))).first
}

/**
 * Street view's state (`StreetView.vue`, `Map.vue`'s `streetView` and `pipSwapped`): the image shown and the one it's
 * leaving, the view, the sequence and neighbours, and the screen's layout. The session loads into it; the panorama
 * and the chrome read it.
 */
@Stable
class StreetViewState {
    var imageId by mutableStateOf<String?>(null)
    var current by mutableStateOf<LoadedImage?>(null)
    /** The texture shown for [current], which sharpens as larger ones arrive. */
    var texture by mutableStateOf<String?>(null)
    var leaving by mutableStateOf<Pair<LoadedImage, String>?>(null)
    var leavingView by mutableStateOf<StreetView?>(null)
    /** 0 while the old image is up, 1 once the new one has crossfaded in. */
    var transition by mutableFloatStateOf(1f)
    var view by mutableStateOf(StreetView(0.0, 0.0, 0.0))
    var sequence by mutableStateOf<List<String>?>(null)
    var neighbours by mutableStateOf<List<StreetNeighbour>>(emptyList())
    var loading by mutableStateOf(false)
    var failure by mutableStateOf<StreetFailure?>(null)
    /** True once the map is large and the imagery in the inset. */
    var swapped by mutableStateOf(false)
    /** What the first panorama faces, from the open request. */
    var target: Coordinates? = null
    /** The panorama view's width / height. */
    var aspect by mutableFloatStateOf(0.5f)
    /** Street view's entry, 0 closed to 1 open; predictive back drives [back]. */
    val enter = Animatable(0f)
    /** The map's move into the inset; it waits for [enter] when the imagery grows from the peek. */
    val mapEnter = Animatable(0f)
    /** The peek the imagery grows from, in root coordinates, with its thumbnail; null for every other way in. */
    var origin by mutableStateOf<StreetOrigin?>(null)
    /** The swap between imagery and map, 0 with the imagery large to 1 with the map large. */
    val swapProgress = Animatable(0f)
    var back by mutableFloatStateOf(0f)
    /** Whether opening street view turned the coverage on (`autoEnabledStreetView`). */
    var autoEnabledCoverage = false
    var attempt by mutableStateOf(0)
    /** Moves to another image, replacing the route; set by the session. */
    var moveTo: ((String) -> Unit)? = null
    /** The panorama's renderer while its view is up. */
    var renderer by mutableStateOf<PanoramaRenderer?>(null)

    val layers: List<PanoramaLayer> get() {
        val image = current ?: return emptyList()
        val key = texture ?: return emptyList()
        val shown = PanoramaLayer(key, image.model, image.rotation, view, if (leaving != null) transition else 1f)
        val (old, oldKey) = leaving ?: return listOf(shown)
        val oldView = leavingView ?: view
        return listOf(PanoramaLayer(oldKey, old.model, old.rotation, oldView, 1f), shown)
    }

    /** The view kept inside the current photo's frame. */
    fun clamp(next: StreetView): StreetView {
        val image = current ?: return next
        return clampView(next, image.model, image.ownHeading, aspect.toDouble())
    }

    val pegman: Pegman? get() {
        val image = current ?: return null
        return Pegman(image.position, view.heading, horizontalFov(verticalFov(view.zoom), aspect.toDouble()))
    }

    fun reset() {
        imageId = null
        current = null
        texture = null
        leaving = null
        leavingView = null
        transition = 1f
        sequence = null
        neighbours = emptyList()
        loading = false
        failure = null
        swapped = false
        target = null
        renderer = null
        back = 0f
        origin = null
    }
}

val LocalStreetView = staticCompositionLocalOf<StreetViewState> { error("StreetViewState is provided by the shell") }
