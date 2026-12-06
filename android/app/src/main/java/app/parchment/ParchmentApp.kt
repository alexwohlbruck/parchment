package app.parchment

import android.app.Application
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ProcessLifecycleOwner
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.svg.SvgDecoder
import org.maplibre.android.MapLibre
import org.maplibre.android.module.http.HttpRequestUtil

class ParchmentApp : Application(), SingletonImageLoader.Factory {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        MapLibre.getInstance(this)
        container = AppContainer(this)
        HttpRequestUtil.setOkHttpClient(container.mapHttpClient)
        // Stands in for the web's realtime reconnect until the app has a WebSocket client.
        ProcessLifecycleOwner.get().lifecycle.addObserver(
            LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_START) container.appPreferences.foregrounded() },
        )
    }

    /** Remote images share the app's HTTP client, which names the app: Wikimedia refuses anonymous clients. */
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components {
                add(OkHttpNetworkFetcherFactory(callFactory = { container.imageHttpClient }))
                // Brand logos from Wikidata are SVG.
                add(SvgDecoder.Factory())
            }
            .build()
}
