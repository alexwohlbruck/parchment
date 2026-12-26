package app.parchment.services.map

import android.content.Context
import app.parchment.ParchmentApp
import org.maplibre.android.MapLibre
import org.maplibre.android.module.http.HttpRequestUtil

/** Makes MapLibre ready, once: at launch, or when something first needs it after a start with another engine. Main thread. */
object MapLibreStart {
    private var done = false

    fun ensure(context: Context) {
        if (done) return
        done = true
        val app = context.applicationContext as ParchmentApp
        MapLibre.getInstance(app)
        // Offline, the engine would stop asking its HTTP client at all, so bundled and saved files would go unanswered.
        MapLibre.setConnected(true)
        HttpRequestUtil.setOkHttpClient(app.container.mapHttpClient)
    }
}
