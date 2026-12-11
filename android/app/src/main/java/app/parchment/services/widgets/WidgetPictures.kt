package app.parchment.services.widgets

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.core.graphics.scale
import app.parchment.AppContainer
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Pictures widgets show, saved in the app's files at widget size; widgets can't load from the network. */
internal object WidgetPictures {
    /** The picture at [url] as [name], at most [side] pixels on its long side; null when it can't be read. */
    suspend fun save(container: AppContainer, url: String?, name: String, side: Int): String? = url?.let {
        withContext(Dispatchers.IO) {
            WidgetTransit.attempt {
                val bitmap = URL(it).openStream().use(BitmapFactory::decodeStream) ?: return@attempt null
                val scale = minOf(1f, side.toFloat() / maxOf(bitmap.width, bitmap.height))
                container.widgetStore.picture(name).outputStream().use { out ->
                    bitmap.scale((bitmap.width * scale).toInt(), (bitmap.height * scale).toInt()).compress(Bitmap.CompressFormat.JPEG, 82, out)
                }
                name
            }
        }
    }
}
