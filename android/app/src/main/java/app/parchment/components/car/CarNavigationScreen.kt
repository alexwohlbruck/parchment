package app.parchment.components.car

import androidx.car.app.AppManager
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.Alert
import androidx.car.app.model.AlertCallback
import androidx.car.app.model.CarText
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.CarColor
import androidx.car.app.model.CarIcon
import androidx.car.app.model.DateTimeWithZone
import androidx.car.app.model.Header
import androidx.car.app.model.MessageTemplate
import androidx.car.app.model.Distance
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.Destination
import androidx.car.app.navigation.model.Lane
import androidx.car.app.navigation.model.LaneDirection
import androidx.car.app.navigation.model.Maneuver
import androidx.car.app.navigation.model.MapController
import androidx.car.app.navigation.model.MapWithContentTemplate
import androidx.car.app.navigation.model.MessageInfo
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.car.app.navigation.model.RoutingInfo
import androidx.car.app.navigation.model.Step
import androidx.car.app.navigation.model.TravelEstimate
import androidx.car.app.navigation.model.Trip
import androidx.lifecycle.lifecycleScope
import app.parchment.R
import app.parchment.components.guidance.BannerContent
import app.parchment.components.guidance.bannerContent
import app.parchment.lib.car.CarShownEstimate
import app.parchment.lib.car.CarTimeColor
import app.parchment.lib.car.carDistance
import app.parchment.lib.car.carLanes
import app.parchment.lib.car.carManeuver
import app.parchment.lib.car.carManeuverType
import app.parchment.lib.car.carShownEstimate
import app.parchment.lib.car.carStepSeconds
import app.parchment.lib.car.carTimeColor
import app.parchment.lib.directions.DrivingSide
import app.parchment.lib.directions.ManeuverKind
import app.parchment.lib.guidance.DistanceUnit
import app.parchment.lib.guidance.NavStep
import app.parchment.lib.guidance.lanesAhead
import app.parchment.lib.guidance.offerHeadline
import app.parchment.lib.guidance.roadLabel
import app.parchment.lib.guidance.roadText
import app.parchment.lib.guidance.ManeuverLook
import app.parchment.lib.guidance.maneuverLook
import app.parchment.stores.UnitSystem
import app.parchment.stores.guidance.GuidanceState
import app.parchment.stores.guidance.GuidanceStatus
import app.parchment.stores.guidance.RouteOfferEvent
import java.util.TimeZone
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import app.parchment.components.guidance.panels.ParkingSearch
import app.parchment.components.guidance.panels.nearRideEnd
import app.parchment.components.guidance.panels.rideParkingDestination

/**
 * Guidance on the car (14h-b): a `NavigationTemplate` mirroring the phone banner from the same [GuidanceState], and the
 * trip sent to `NavigationManager` for the cluster and other surfaces, only when what it shows changes.
 */
class CarNavigationScreen(carContext: CarContext, private val session: CarMainSession) : Screen(carContext) {
    private val container = session.container
    private val store = container.guidanceStore
    private var sentTrip: SentTrip? = null
    private val parking = ParkingSearch(container.routeSearchService, store.stops)

    init {
        marker = MARKER
        lifecycleScope.launch {
            store.state.map { state ->
                if (state.status == GuidanceStatus.Navigating && nearRideEnd(state)) rideParkingDestination(state) else null
            }.distinctUntilChanged().collectLatest { destination ->
                if (destination != null) parking.find(destination)
                invalidate()
            }
        }
        lifecycleScope.launch {
            store.state.collect { state ->
                sendTrip(state)
                invalidate()
            }
        }
        lifecycleScope.launch { store.routeOffer.collect(::showOffer) }
    }

    private val alerts get() = carContext.getCarService(AppManager::class.java)
    private var shownOffer: RouteOfferEvent? = null

    /** The phone's faster-route offer as a car alert; taking or waving it off here answers it on the phone too. */
    private fun showOffer(offer: RouteOfferEvent?) {
        if (shownOffer != null && offer !== shownOffer) alerts.dismissAlert(OFFER_ALERT_ID)
        shownOffer = offer
        if (offer == null) return
        val take = Action.Builder().setTitle(t.t("guidance.alternatives.switch")).setOnClickListener {
            shownOffer = null
            alerts.dismissAlert(OFFER_ALERT_ID)
            offer.accept()
        }.build()
        val alert = Alert.Builder(OFFER_ALERT_ID, CarText.create(offerHeadline(offer.reason, offer.saved, t)), OFFER_ALERT_MS)
            .addAction(take)
            .setCallback(object : AlertCallback {
                override fun onCancel(reason: Int) {
                    if (shownOffer === offer && reason == AlertCallback.REASON_USER_ACTION) offer.dismiss()
                }

                override fun onDismiss() = Unit
            })
        offer.via?.let { alert.setSubtitle(CarText.create(t.t("guidance.alternatives.via", mapOf("street" to it)))) }
        alerts.showAlert(alert.build())
    }

    private val metric get() = container.appStore.unitSystem.value == UnitSystem.Metric
    private val t get() = container.strings

    override fun onGetTemplate(): Template {
        val state = store.state.value
        if (state.status == GuidanceStatus.Arrived) return arrival(state)
        val template = NavigationTemplate.Builder()
            .setBackgroundColor(carPalette(session).card.let { CarColor.createCustom(it.day, it.night) })
            .setActionStrip(actions())
            .setMapActionStrip(mapActions(carContext, session))
        val info = message(state)
        if (info != null) template.setNavigationInfo(info) else routing(state)?.let(template::setNavigationInfo)
        estimate(state)?.let(template::setDestinationTravelEstimate)
        return template.build()
    }

    private fun arrival(state: GuidanceState): Template {
        val done = Action.Builder().setTitle(t.t("guidance.arrival.done")).setOnClickListener { store.end() }
        val next = state.nextLeg?.let {
            Action.Builder().setTitle(t.t("guidance.arrival.continue")).setOnClickListener { store.startNextLeg() }
        }
        return arrivalTemplate(carTitle(state.destinationLabel ?: t.t("guidance.arrival.destination")), t.t("guidance.banner.arrived"),
            CarGlyphs.maneuver(ManeuverKind.Arrive, CarColor.DEFAULT), done, next, mapActions(carContext, session), carAccent(session))
    }

    /** A line in place of the maneuver: the phone banner's headline. */
    private fun message(state: GuidanceState): MessageInfo? {
        if (state.route == null) return MessageInfo.Builder(t.t("guidance.waitingForLocation")).build()
        return when (val content = bannerContent(state, metric, t)) {
            BannerContent.Waiting -> MessageInfo.Builder(t.t("guidance.waitingForLocation")).build()
            is BannerContent.Headline -> {
                val offlineOffRoute = state.status == GuidanceStatus.Navigating && container.connectivity.isOffline
                MessageInfo.Builder(content.text).apply {
                    (if (offlineOffRoute) t.t("guidance.car.offline.reroute") else content.hint)?.let { setText(it) }
                }.build()
            }
            else -> null
        }
    }

    private fun routing(state: GuidanceState): RoutingInfo? {
        val progress = state.progress ?: return null
        val loading = state.status == GuidanceStatus.Rerouting
        if (progress.turnAround != null) {
            val side = state.route?.drivingSide ?: DrivingSide.Right
            val step = Step.Builder(t.t("guidance.banner.turnAround"))
                .setManeuver(Maneuver.Builder(carManeuverType(ManeuverKind.UTurn, side)).setIcon(CarGlyphs.maneuver(ManeuverLook(ManeuverKind.UTurn, side = side))).build()).build()
            return RoutingInfo.Builder().setCurrentStep(step, distance(0.0)).build()
        }
        val next = progress.summary.next ?: return null
        val builder = RoutingInfo.Builder().setLoading(loading)
        if (loading) return builder.build()
        val lanes = lanesAhead(state.lanePlans, next, progress.summary.distanceToNext, progress.puck.speed)
        builder.setCurrentStep(step(next, state, lanes = lanes != null), distance(progress.summary.distanceToNext ?: 0.0))
        progress.summary.then?.let { builder.setNextStep(step(it, state, lanes = false)) }
        return builder.build()
    }

    private fun step(next: NavStep, state: GuidanceState, lanes: Boolean): Step {
        val kind = next.kind
        val side = state.route?.drivingSide ?: DrivingSide.Right
        val look = state.route?.let { maneuverLook(it, next) } ?: ManeuverLook(kind)
        val spec = carManeuver(next.instruction, kind, side, look.shape)
        val maneuver = Maneuver.Builder(spec.type).setIcon(CarGlyphs.maneuver(look))
        spec.exitNumber?.let(maneuver::setRoundaboutExitNumber)
        spec.exitAngle?.let(maneuver::setRoundaboutExitAngle)
        val road = app.parchment.lib.guidance.bannerRoad(next.instruction, kind, state.destinationLabel, t)
        val step = Step.Builder(carTitle(road)).setManeuver(maneuver.build()).setRoad(road)
        val plan = state.lanePlans[next.index]
        val directionsByLane = if (lanes && plan != null) carLanes(plan, kind, side) else emptyList()
        if (plan != null && directionsByLane.all { it.isNotEmpty() } && directionsByLane.any { lane -> lane.any { it.recommended } }) {
            directionsByLane.forEach { directions ->
                step.addLane(Lane.Builder().apply { directions.forEach { addDirection(LaneDirection.create(it.shape, it.recommended)) } }.build())
            }
            step.setLanesImage(CarGlyphs.lanes(plan, kind, side))
        }
        return step.build()
    }

    private fun distance(meters: Double): Distance {
        val shown = carDistance(meters, metric)
        val unit = when (shown.unit) {
            DistanceUnit.M -> Distance.UNIT_METERS
            DistanceUnit.Km -> Distance.UNIT_KILOMETERS
            DistanceUnit.Ft -> Distance.UNIT_FEET
            DistanceUnit.Mi -> Distance.UNIT_MILES
        }
        return Distance.create(shown.value, unit)
    }

    /** To the next maneuver, for the cluster's step. */
    private fun stepEstimate(state: GuidanceState): TravelEstimate? {
        val progress = state.progress ?: return null
        val summary = progress.summary
        val meters = summary.distanceToNext ?: return null
        val seconds = carStepSeconds(meters, progress.puck.speed, summary.remainingMeters, summary.remainingSeconds)
        val arrival = System.currentTimeMillis() + (seconds * 1000).toLong()
        return TravelEstimate.Builder(distance(meters), DateTimeWithZone.create(arrival, TimeZone.getDefault()))
            .setRemainingTimeSeconds(seconds.toLong())
            .build()
    }

    private fun estimate(state: GuidanceState): TravelEstimate? {
        val summary = state.progress?.summary ?: return null
        val now = System.currentTimeMillis()
        val arrival = now + (summary.remainingSeconds * 1000).toLong()
        val color = when (carTimeColor(summary.remainingSeconds, state.segments.lastOrNull()?.endTime?.toEpochMilli(), now)) {
            CarTimeColor.OnTime -> CarColor.GREEN
            CarTimeColor.Late -> CarColor.YELLOW
            CarTimeColor.VeryLate -> CarColor.RED
        }
        return TravelEstimate.Builder(distance(summary.remainingMeters), DateTimeWithZone.create(arrival, TimeZone.getDefault()))
            .setRemainingTimeSeconds(summary.remainingSeconds.toLong())
            .setRemainingTimeColor(color)
            .build()
    }

    /** Route options, Mute and End. */
    private fun actions(): ActionStrip {
        val strip = ActionStrip.Builder()
        val state = store.state.value
        val destination = rideParkingDestination(state)
        if (destination != null && parking.offered(state)) {
            strip.addAction(Action.Builder().setIcon(carIcon(carContext, R.drawable.ic_local_parking))
                .setOnClickListener {
                    if (parking.offered(store.state.value) && parking.available(destination)) {
                        screenManager.push(CarParkingScreen(carContext, session, parking, destination))
                    }
                }.build())
        }
        strip.addAction(Action.Builder().setIcon(carIcon(carContext, R.drawable.ic_more_vert))
            .setOnClickListener { screenManager.push(CarRouteOptionsScreen(carContext, session)) }.build())
        strip.addAction(Action.Builder().setIcon(carIcon(carContext, if (store.isMuted) R.drawable.ic_volume_off else R.drawable.ic_volume_up))
            .setOnClickListener {
                store.toggleMute()
                invalidate()
            }.build())
        strip.addAction(Action.Builder().setIcon(carIcon(carContext, R.drawable.ic_close)).setTitle(t.t("guidance.exitShort"))
            .setOnClickListener { store.end() }.build())
        return strip.build()
    }

    /**
     * The trip for the cluster, the head-up display and Android Auto's other surfaces: the next maneuver with its lanes
     * and its own estimate, then the destination's. Re-sent when the step, the lanes or the shown estimate changes.
     */
    private fun sendTrip(state: GuidanceState) {
        val route = state.route ?: return
        val progress = state.progress ?: return
        val summary = progress.summary
        val shown = carShownEstimate(summary.remainingSeconds, summary.remainingMeters, metric)
        val next = summary.next
        val lanes = next != null && lanesAhead(state.lanePlans, next, summary.distanceToNext, progress.puck.speed) != null
        val rerouting = state.status == GuidanceStatus.Rerouting
        val key = SentTrip(next?.index, lanes, shown, rerouting)
        if (key == sentTrip) return
        sentTrip = key
        val trip = Trip.Builder().setLoading(rerouting)
        val road = if (state.signalLost) t.t("guidance.signalLost") else roadText(roadLabel(route, progress.puck.s), t)
        trip.setCurrentRoad(road)
        val estimate = estimate(state)
        if (state.status != GuidanceStatus.Rerouting && estimate != null) {
            next?.let { trip.addStep(step(it, state, lanes), stepEstimate(state) ?: estimate) }
            trip.addDestination(Destination.Builder().setName(state.destinationLabel ?: t.t("guidance.arrival.destination")).build(), estimate)
        }
        session.updateTrip(trip.build())
    }

    companion object {
        /** Where the route options return to once a choice is made. */
        const val MARKER = "guidance"
        private const val OFFER_ALERT_ID = 1
        private const val OFFER_ALERT_MS = 10_000L
    }
}

/** What the trip sent to Android Auto last showed; rerouting is part of it, so the spinner clears once a route arrives. */
private data class SentTrip(val step: Int?, val lanes: Boolean, val estimate: CarShownEstimate, val rerouting: Boolean)

/** Arrived: where, then Continue to the next stop or Done, which ends guidance and returns to the map. */
fun arrivalTemplate(
    destination: CarText,
    headline: String,
    icon: CarIcon,
    done: Action.Builder,
    next: Action.Builder?,
    mapActions: ActionStrip,
    accent: CarColor = CarColor.PRIMARY,
): Template {
    val message = MessageTemplate.Builder(headline).setHeader(Header.Builder().setTitle(destination).build()).setIcon(icon)
    next?.let { message.addAction(it.setFlags(Action.FLAG_PRIMARY).setBackgroundColor(accent).build()) }
    message.addAction((if (next == null) done.setFlags(Action.FLAG_PRIMARY).setBackgroundColor(accent) else done).build())
    return MapWithContentTemplate.Builder().setContentTemplate(message.build())
        .setMapController(MapController.Builder().setMapActionStrip(mapActions).build()).build()
}
