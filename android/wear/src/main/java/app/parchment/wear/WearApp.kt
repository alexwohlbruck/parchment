package app.parchment.wear

import android.app.Application
import android.content.Context

class WearApp : Application() {
    lateinit var container: WearContainer

    override fun onCreate() {
        super.onCreate()
        container = WearContainer(this)
    }
}

val Context.container: WearContainer get() = (applicationContext as WearApp).container
