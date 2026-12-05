package app.parchment

import android.app.Application
import org.maplibre.android.MapLibre

class ParchmentApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        MapLibre.getInstance(this)
        container = AppContainer(this)
    }
}
