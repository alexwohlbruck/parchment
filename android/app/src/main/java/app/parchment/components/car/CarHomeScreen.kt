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
import app.parchment.lib.units.formatDistance
import app.parchment.stores.UnitSystem
import app.parchment.types.FrequentType

/** The car's root (14h-a): the map, with a Search button that opens the suggestions over it. */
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

/** A place: the name, then its drive time or straight-line distance and address; choosing it opens the preview. */
fun placeRow(carContext: CarContext, session: CarMainSession, place: CarPlace, detail: String? = null, icon: Int = R.drawable.ic_location_on): Row {
    val container = session.container
    val metric = container.appStore.unitSystem.value == UnitSystem.Metric
    val distance = if (detail == null) container.carPlanner.here?.let { formatDistance(distanceMeters(it, place.coordinates), metric) } else null
    val text = listOfNotNull(detail ?: distance, place.subtitle).joinToString(" · ")
    return Row.Builder().setTitle(carTitle(place.title)).setImage(carIcon(carContext, icon, tinted = true)).apply { if (text.isNotEmpty()) addText(text) }
        .setOnClickListener { session.carContext.getCarService(androidx.car.app.ScreenManager::class.java).push(CarPreviewScreen(carContext, session, place)) }
        .build()
}

fun frequentIcon(type: String?): Int = when (type) {
    FrequentType.HOME -> R.drawable.ic_home
    FrequentType.WORK -> R.drawable.ic_work
    FrequentType.SCHOOL -> R.drawable.ic_school
    else -> R.drawable.ic_star
}

fun mapActions(carContext: CarContext, session: CarMainSession): ActionStrip =
    mapActions(carContext, session.map.isFollowing, session.map::recenter, session.map::zoom,
        overview = if (session.map.isGuiding) session.map::showOverview else null)

/** Pan, then Recenter once the map has moved (else the trip overview while guiding), zoom in and zoom out. */
fun mapActions(
    context: android.content.Context,
    following: Boolean,
    recenter: () -> Unit,
    zoom: (Double) -> Unit,
    overview: (() -> Unit)? = null,
): ActionStrip {
    val strip = ActionStrip.Builder().addAction(Action.PAN)
    when {
        !following -> strip.addAction(Action.Builder().setIcon(carIcon(context, R.drawable.ic_my_location)).setOnClickListener { recenter() }.build())
        overview != null -> strip.addAction(Action.Builder().setIcon(carIcon(context, R.drawable.ic_route)).setOnClickListener { overview() }.build())
    }
    strip.addAction(Action.Builder().setIcon(carIcon(context, R.drawable.ic_add)).setOnClickListener { zoom(1.0) }.build())
    strip.addAction(Action.Builder().setIcon(carIcon(context, R.drawable.ic_remove)).setOnClickListener { zoom(-1.0) }.build())
    return strip.build()
}

/** A title the host shortens at the end, never the start. */
fun carTitle(title: String): CarText =
    carTitleVariants(title).let { variants -> CarText.Builder(variants.first()).apply { variants.drop(1).forEach(::addVariant) }.build() }

/** A vector icon; [tinted] ones take the host's text colour, so they read on light and dark cards alike. */
fun carIcon(context: android.content.Context, drawable: Int, tinted: Boolean = false): CarIcon =
    CarIcon.Builder(IconCompat.createWithResource(context, drawable)).apply { if (tinted) setTint(CarColor.DEFAULT) }.build()
