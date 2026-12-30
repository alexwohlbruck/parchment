package app.parchment.components.car

import android.content.Intent
import android.content.res.Configuration
import androidx.car.app.AppManager
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import app.parchment.ParchmentApp
import app.parchment.R
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * The instrument cluster (14h-c): a map of its own following the puck, with the route while guiding. The next maneuver
 * and lanes reach the cluster from the main session's `updateTrip`; this session never talks to that one, and may be
 * the only one running.
 */
class CarClusterSession : Session() {
    private lateinit var map: CarMapSurface

    override fun onCreateScreen(intent: Intent): Screen {
        val container = (carContext.applicationContext as ParchmentApp).container
        map = CarMapSurface(carContext, container, lifecycleScope, cluster = true)
        carContext.getCarService(AppManager::class.java).setSurfaceCallback(map)
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) = map.setSessionVisible(true)
            override fun onStop(owner: LifecycleOwner) = map.setSessionVisible(false)
            override fun onDestroy(owner: LifecycleOwner) = map.release()
        })
        lifecycleScope.launch {
            container.guidanceStore.state.map { it.carRoute }.distinctUntilChanged().collect(map::setGuiding)
        }
        return CarClusterScreen(carContext)
    }

    override fun onCarConfigurationChanged(newConfiguration: Configuration) {
        map.setDark(carContext.isDarkMode)
    }
}

/** The cluster shows only the map; the template's one action is the app's mark, which the template requires. */
private class CarClusterScreen(carContext: CarContext) : Screen(carContext) {
    override fun onGetTemplate(): Template = NavigationTemplate.Builder()
        .setActionStrip(ActionStrip.Builder().addAction(Action.Builder().setIcon(carIcon(carContext, R.drawable.parchment_logo, tint = null)).setOnClickListener {}.build()).build())
        .build()
}
