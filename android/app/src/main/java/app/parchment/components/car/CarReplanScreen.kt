package app.parchment.components.car

import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.Header
import androidx.car.app.model.MessageTemplate
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.MapController
import androidx.car.app.navigation.model.MapWithContentTemplate
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import app.parchment.R
import app.parchment.lib.car.CarReplanOffer

/**
 * The phone's trip isn't a drive: driving directions to the same place, or back to the map. Taking them plans the
 * drive and starts it, which ends the phone's guidance.
 */
class CarReplanScreen(carContext: CarContext, private val session: CarMainSession, val offer: CarReplanOffer) : Screen(carContext) {
    private val t = session.container.strings

    /** Closed because the trip changed, not by the driver; anything else (back or Drive) keeps it from showing again. */
    var withdrawn = false

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) {
                if (!withdrawn) session.dismissReplan(offer.key)
            }
        })
    }

    override fun onGetTemplate(): Template {
        val drive = Action.Builder().setTitle(t.t("guidance.car.replan.accept"))
            .setIcon(carIcon(carContext, R.drawable.ic_navigation, carOnAccent(session)))
            .setFlags(Action.FLAG_PRIMARY).setBackgroundColor(carAccent(session))
            .setOnClickListener {
                screenManager.pop()
                screenManager.push(CarPreviewScreen(carContext, session, offer.place, startWhenPlanned = true))
            }.build()
        val message = MessageTemplate.Builder(t.t("guidance.car.replan.title", mapOf("place" to offer.place.title)))
            .setHeader(Header.Builder().setStartHeaderAction(Action.BACK).setTitle(carTitle(offer.place.title)).build())
            .setIcon(carIcon(carContext, R.drawable.ic_directions_car))
            .addAction(drive)
        return MapWithContentTemplate.Builder().setContentTemplate(message.build())
            .setMapController(MapController.Builder().setMapActionStrip(mapActions(carContext, session)).build()).build()
    }
}
