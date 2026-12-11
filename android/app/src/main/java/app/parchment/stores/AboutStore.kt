package app.parchment.stores

import android.content.res.AssetManager
import app.parchment.lib.about.Credits
import app.parchment.lib.about.MapAttribution
import kotlinx.coroutines.flow.MutableStateFlow

/** Whether About is showing, and the credits it lists. The map's attribution button and the account menu open it. */
class AboutStore(private val assets: AssetManager) {
    val open = MutableStateFlow(false)

    /** Reads the credits of the map on screen; the attribution control supplies it while the map is shown. */
    val mapAttributions = MutableStateFlow<() -> List<MapAttribution>> { emptyList() }

    val credits: Credits by lazy {
        Credits.parse(read("links.json"), read("contributors.json"), read("open-source.json"))
    }

    private fun read(name: String) = assets.open(name).bufferedReader().use { it.readText() }
}
