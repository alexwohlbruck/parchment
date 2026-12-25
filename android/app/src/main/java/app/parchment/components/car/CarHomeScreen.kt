package app.parchment.components.car

import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.CarColor
import androidx.car.app.model.CarIcon
import androidx.car.app.model.CarText
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.core.graphics.drawable.IconCompat
import app.parchment.R
import app.parchment.lib.car.CarPlace
import app.parchment.lib.car.carTitleVariants
import app.parchment.lib.geo.distanceMeters
import app.parchment.lib.guidance.CameraMode
import app.parchment.lib.units.formatDistance
import app.parchment.stores.UnitSystem
import app.parchment.styles.CarPalette
import app.parchment.styles.carPalette
import app.parchment.types.FrequentType

/**
 * The car's root (14h-a): the map, with a compact Search pill that opens the suggestions over it. Android Auto fades
 * the pill and the map buttons after a few seconds; a tap on the map sends the template again to bring them back.
 */
class CarHomeScreen(carContext: CarContext, private val session: CarMainSession) : Screen(carContext) {
    override fun onGetTemplate(): Template {
        val search = Action.Builder().setIcon(carIcon(carContext, R.drawable.ic_search)).setTitle(session.container.strings.t("general.search"))
            .setOnClickListener { screenManager.push(CarSuggestionsScreen(carContext, session)) }.build()
        return NavigationTemplate.Builder()
            .setActionStrip(ActionStrip.Builder().addAction(search).build())
            .setMapActionStrip(mapActions(carContext, session))
            .build()
    }
}

/** A place: its POI icon and name, then its drive time, distance and address; choosing it opens the preview. */
fun placeRow(carContext: CarContext, session: CarMainSession, place: CarPlace, driveTime: String? = null, icon: CarIcon? = null): Row {
    val container = session.container
    val metric = container.appStore.unitSystem.value == UnitSystem.Metric
    val distance = container.carPlanner.here?.let { formatDistance(distanceMeters(it, place.coordinates), metric) }
    val text = listOfNotNull(driveTime, distance, place.subtitle).joinToString(" · ")
    val image = icon ?: session.placeIcons.icon(place.icon, carContext.isDarkMode)
    return Row.Builder().setTitle(carTitle(place.title)).setImage(image).apply { if (text.isNotEmpty()) addText(text) }
        .setOnClickListener { session.carContext.getCarService(androidx.car.app.ScreenManager::class.java).push(CarPreviewScreen(carContext, session, place)) }
        .build()
}

fun frequentIcon(type: String?): Int = when (type) {
    FrequentType.HOME -> R.drawable.ic_home
    FrequentType.WORK -> R.drawable.ic_work
    FrequentType.SCHOOL -> R.drawable.ic_school
    else -> R.drawable.ic_star
}

fun mapActions(carContext: CarContext, session: CarMainSession): ActionStrip {
    val map = session.map
    return mapActions(carContext, map.isFollowing, map::recenter, map::zoom,
        overview = if (map.isGuiding) map::showOverview else null,
        camera = if (map.isGuiding) null else CameraToggle(map.cameraMode, map::cycleCameraMode))
}

/** The idle map's view button: what it shows now, and the next mode a press switches to, as the phone's camera button. */
data class CameraToggle(val mode: CameraMode, val cycle: () -> Unit)

/**
 * Pan, then Recenter once the map has moved; while following, the trip overview when guiding or the view button when
 * roaming; then zoom in and zoom out. Zooming keeps following; only a pan leaves it.
 */
fun mapActions(
    context: android.content.Context,
    following: Boolean,
    recenter: () -> Unit,
    zoom: (Double) -> Unit,
    overview: (() -> Unit)? = null,
    camera: CameraToggle? = null,
): ActionStrip {
    val strip = ActionStrip.Builder().addAction(Action.PAN)
    when {
        !following -> strip.addAction(Action.Builder().setIcon(carIcon(context, R.drawable.ic_my_location)).setOnClickListener { recenter() }.build())
        overview != null -> strip.addAction(Action.Builder().setIcon(carIcon(context, R.drawable.ic_route)).setOnClickListener { overview() }.build())
        camera != null -> strip.addAction(Action.Builder().setIcon(carIcon(context, cameraIcon(camera.mode))).setOnClickListener { camera.cycle() }.build())
    }
    strip.addAction(Action.Builder().setIcon(carIcon(context, R.drawable.ic_add)).setOnClickListener { zoom(1.0) }.build())
    strip.addAction(Action.Builder().setIcon(carIcon(context, R.drawable.ic_remove)).setOnClickListener { zoom(-1.0) }.build())
    return strip.build()
}

/** The phone camera button's icons: a box for 3D, the arrow for heading-up, a compass for north-up. */
private fun cameraIcon(mode: CameraMode): Int = when (mode) {
    CameraMode.Follow3d -> R.drawable.ic_view_in_ar
    CameraMode.HeadingUp -> R.drawable.ic_navigation
    CameraMode.NorthUp -> R.drawable.ic_explore
}

/** A title the host shortens at the end, never the start. */
fun carTitle(title: String): CarText =
    carTitleVariants(title).let { variants -> CarText.Builder(variants.first()).apply { variants.drop(1).forEach(::addVariant) }.build() }

/** A vector icon in [tint]: the host's text colour by default, so it reads on light and dark cards alike; null keeps its own. */
fun carIcon(context: android.content.Context, drawable: Int, tint: CarColor? = CarColor.DEFAULT): CarIcon =
    CarIcon.Builder(IconCompat.createWithResource(context, drawable)).apply { tint?.let(::setTint) }.build()

/** The phone theme's colours for the car, read each time so a new wallpaper or accent shows on the next template. */
fun carPalette(session: CarMainSession): CarPalette = session.container.themeStore.accent.value.carPalette(session.carContext)

/** The phone's accent, day and night, for the one loud action and the icons that mark the user's own places. */
fun carAccent(session: CarMainSession): CarColor = carPalette(session).primary.let { CarColor.createCustom(it.day, it.night) }

/** What reads on [carAccent]: the icon on the one loud action. */
fun carOnAccent(session: CarMainSession): CarColor = carPalette(session).onPrimary.let { CarColor.createCustom(it.day, it.night) }
