package app.parchment.services.place

import android.content.res.AssetManager
import app.parchment.types.Coordinates
import app.parchment.lib.place.WhatFreeWords
import app.parchment.lib.place.decodeRegions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** The bundled what3words grid, read off the main thread on first use and kept for the session. */
class WhatFreeWordsService(private val assets: AssetManager) {
    private val lock = Mutex()
    private var loaded: WhatFreeWords? = null

    /** The three words for a point, or null when the data can't be read or the point has no square. */
    suspend fun words(lat: Double, lng: Double): String? = runCatching { load().latLngToWords(lat, lng) }.getOrNull()

    /** The point a three-word address names, or null for words not on the list. */
    suspend fun coordinates(address: String): Coordinates? =
        runCatching { load().wordsToLatLng(address) }.getOrNull()?.let { (lat, lng) -> Coordinates(lat, lng) }

    private suspend fun load(): WhatFreeWords = lock.withLock {
        loaded ?: withContext(Dispatchers.IO) {
            val words = assets.open("whatfreewords-words.txt").bufferedReader().use { it.readText() }.trimEnd().split('\n')
            val regions = decodeRegions(assets.open("whatfreewords-regions.bin").use { it.readBytes() })
            WhatFreeWords(words, regions)
        }.also { loaded = it }
    }
}
