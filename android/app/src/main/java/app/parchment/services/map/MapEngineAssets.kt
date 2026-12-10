package app.parchment.services.map

import android.content.res.AssetManager
import android.graphics.BitmapFactory
import android.util.Log
import app.parchment.lib.mapglobe.GLOBE_SKY_IMAGES
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.maplibre.android.maps.MapLibreMap

private const val MODEL_PACK = "models/objects.pack"
private const val TAG = "MapEngineAssets"

/** The bundled files the engine takes once: the 3D objects' model pack and the globe sky's images. */
class MapEngineAssets(private val assets: AssetManager) {
    private val loading = Mutex()
    private var models: ByteArray? = null
    private var skyGivenTo: MapLibreMap? = null

    /** The same bytes on every call, so the engine parses the pack once. */
    suspend fun modelPack(): ByteArray? = loading.withLock {
        models ?: withContext(Dispatchers.IO) { read(MODEL_PACK) { it.readBytes() } }?.also { models = it }
    }

    /** Decodes each image off the main thread and hands it over before decoding the next, once per map. */
    suspend fun handGlobeSkyImages(map: MapLibreMap) {
        if (skyGivenTo === map) return
        skyGivenTo = map
        GLOBE_SKY_IMAGES.forEachIndexed { kind, name ->
            val bitmap = withContext(Dispatchers.IO) { read(name, BitmapFactory::decodeStream) } ?: return@forEachIndexed
            withContext(Dispatchers.Main.immediate) { map.setGlobeSkyImage(kind, bitmap) }
        }
    }

    private fun <T> read(name: String, decode: (InputStream) -> T?): T? = try {
        assets.open(name).use(decode)
    } catch (e: IOException) {
        Log.w(TAG, "Missing bundled $name", e)
        null
    }
}
