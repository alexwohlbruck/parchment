package app.parchment.components.map.markers

import android.os.Handler
import android.os.Looper
import androidx.core.graphics.ColorUtils
import app.parchment.lib.geo.distanceMeters
import app.parchment.lib.guidance.inkOn
import app.parchment.types.Coordinates
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.layers.TransitionOptions
import org.maplibre.geojson.Feature
import org.maplibre.geojson.Point

// The web's UserLocationMarker.vue in navigation mode, as map layers: the disc and arrow laid on the map and turned
// to the facing, a dot while the heading is unknown, and a breathing halo while the position is estimated.

/** Where and how the traveller is drawn; a null [bearing] is an unknown heading. */
data class NavigationPose(
    val at: Coordinates,
    val bearing: Double?,
    val color: Int,
    val hex: String,
    val estimated: Boolean,
    val lift: Double,
)

private const val SOURCE = "guidance-self"
private const val HALO = "guidance-self-halo"
private const val DOT = "guidance-self-dot"
private const val ARROW = "guidance-self-arrow"
private const val FADE_MS = 300L
private const val BREATH_MS = 1500L
private const val HALO_RADIUS = 36f
private const val ESTIMATED_OPACITY = 0.55f
/** The web's marker pace: a move under half a pixel or a turn under half a degree isn't redrawn. */
private const val STEP_PX = 0.5
private const val TURN_DEG = 0.5

class NavigationMarker(private val map: MapLibreMap, private val style: Style, private val density: Float) {
    private val main = Handler(Looper.getMainLooper())
    private var drawn: NavigationPose? = null
    private var look: Triple<Int, Boolean, Boolean>? = null
    private var inhale = false
    private val breathe = object : Runnable {
        override fun run() {
            inhale = !inhale
            style.getLayer(HALO)?.setProperties(PropertyFactory.circleRadius(HALO_RADIUS * if (inhale) 1.1f else 0.85f))
            main.postDelayed(this, BREATH_MS)
        }
    }

    init {
        style.addSourceFromJson(SOURCE, """{"type":"geojson","data":{"type":"FeatureCollection","features":[]}}""")
        val fade = TransitionOptions(FADE_MS, 0)
        style.addLayer(
            CircleLayer(HALO, SOURCE).withProperties(
                PropertyFactory.circleRadius(HALO_RADIUS * 0.85f),
                PropertyFactory.circleOpacity(0.16f),
                PropertyFactory.circlePitchAlignment(Property.CIRCLE_PITCH_ALIGNMENT_VIEWPORT),
                PropertyFactory.visibility(Property.NONE),
            ).apply { circleRadiusTransition = TransitionOptions(BREATH_MS, 0) },
        )
        style.addLayer(symbol(DOT, "nav-dot", Property.ICON_ROTATION_ALIGNMENT_VIEWPORT, Property.ICON_PITCH_ALIGNMENT_VIEWPORT).apply { iconOpacityTransition = fade })
        style.addLayer(
            symbol(ARROW, "nav-arrow", Property.ICON_ROTATION_ALIGNMENT_MAP, Property.ICON_PITCH_ALIGNMENT_MAP)
                .withProperties(PropertyFactory.iconRotate(Expression.get("bearing")))
                .apply { iconOpacityTransition = fade },
        )
    }

    private fun symbol(id: String, image: String, rotation: String, pitch: String) = SymbolLayer(id, SOURCE).withProperties(
        PropertyFactory.iconImage(image),
        PropertyFactory.iconAllowOverlap(true),
        PropertyFactory.iconIgnorePlacement(true),
        PropertyFactory.iconRotationAlignment(rotation),
        PropertyFactory.iconPitchAlignment(pitch),
        PropertyFactory.symbolHeightOffset(Expression.get("lift")),
        PropertyFactory.symbolHeightAnchor(Property.SYMBOL_HEIGHT_ANCHOR_GROUND),
    )

    fun draw(pose: NavigationPose?) {
        if (pose == null) {
            if (drawn != null) style.getSourceAs<org.maplibre.android.style.sources.GeoJsonSource>(SOURCE)?.setGeoJson(org.maplibre.geojson.FeatureCollection.fromFeatures(emptyList()))
            drawn = null
            return
        }
        val known = pose.bearing != null
        val next = Triple(pose.color, pose.estimated, known)
        if (next != look) restyle(pose, known, look)
        look = next
        val previous = drawn
        if (!moved(previous, pose)) return
        val bearing = pose.bearing ?: previous?.bearing ?: 0.0
        drawn = pose.copy(bearing = bearing.takeIf { pose.bearing != null } ?: previous?.bearing)
        val feature = Feature.fromGeometry(Point.fromLngLat(pose.at.lng, pose.at.lat)).apply {
            addNumberProperty("bearing", bearing)
            addNumberProperty("lift", pose.lift)
        }
        style.getSourceAs<org.maplibre.android.style.sources.GeoJsonSource>(SOURCE)?.setGeoJson(feature)
    }

    private fun restyle(pose: NavigationPose, known: Boolean, was: Triple<Int, Boolean, Boolean>?) {
        if (was == null || was.first != pose.color || was.second != pose.estimated) {
            style.addImage("nav-arrow", navigationArrow(pose.color, android.graphics.Color.parseColor(inkOn(pose.hex)), pose.estimated, density))
            style.addImage("nav-dot", navigationDot(pose.color, density))
            style.getLayer(HALO)?.setProperties(
                PropertyFactory.circleColor(ColorUtils.setAlphaComponent(pose.color, 255)),
                PropertyFactory.visibility(if (pose.estimated) Property.VISIBLE else Property.NONE),
            )
            main.removeCallbacks(breathe)
            if (pose.estimated) main.post(breathe)
        }
        val shown = if (pose.estimated) ESTIMATED_OPACITY else 1f
        style.getLayer(ARROW)?.setProperties(PropertyFactory.iconOpacity(if (known) shown else 0f))
        style.getLayer(DOT)?.setProperties(PropertyFactory.iconOpacity(if (known) 0f else shown))
    }

    private fun moved(from: NavigationPose?, to: NavigationPose): Boolean {
        if (from == null || from.lift != to.lift) return true
        val turned = to.bearing != null && (from.bearing == null || Math.abs(((to.bearing - from.bearing + 540) % 360) - 180) >= TURN_DEG)
        val metresPerPixel = map.projection.getMetersPerPixelAtLatitude(to.at.lat)
        return turned || distanceMeters(from.at, to.at) >= STEP_PX * metresPerPixel
    }

    fun remove() {
        main.removeCallbacks(breathe)
        if (!style.isFullyLoaded) return
        listOf(ARROW, DOT, HALO).forEach(style::removeLayer)
        style.removeSource(SOURCE)
        style.removeImage("nav-arrow")
        style.removeImage("nav-dot")
    }
}
