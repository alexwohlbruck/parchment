package app.parchment

import android.app.Application
import androidx.work.Configuration
import app.parchment.components.map.engine.resselEngine
import app.parchment.components.shell.LaunchTiming
import app.parchment.lib.map.MapEngineId
import app.parchment.services.map.MapLibreStart
import app.parchment.stores.map.LastMapEngine
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.svg.SvgDecoder

class ParchmentApp : Application(), SingletonImageLoader.Factory, Configuration.Provider {
    lateinit var container: AppContainer
        private set

    /** WorkManager opens at its first use instead of before the app's first line. */
    override val workManagerConfiguration: Configuration get() = Configuration.Builder().build()

    override fun onCreate() {
        super.onCreate()
        LaunchTiming.begin(this)
        val last = LastMapEngine(this)
        val other = resselEngine?.takeIf { last.engine == MapEngineId.Ressel }
        other?.prepare()
        container = AppContainer(this, last)
        if (other == null) MapLibreStart.ensure(this)
        LaunchTiming.mark("stores ready")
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
