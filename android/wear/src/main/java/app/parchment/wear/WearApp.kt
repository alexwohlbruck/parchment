package app.parchment.wear

import android.app.Application
import android.content.Context

class WearApp : Application() {
    lateinit var container: WearContainer

    override fun onCreate() {
        super.onCreate()
        container = WearContainer(this)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_RUNNING_LOW) container.tiles.trim()
    }
}

val Context.container: WearContainer get() = (applicationContext as WearApp).container
