package app.parchment.lib.place

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The encoding half of the server's whatfreewords.test.ts, against the bundled data. */
class WhatFreeWordsTest {
    private val w3w by lazy {
        val assets = File("src/main/assets")
        WhatFreeWords(
            File(assets, "whatfreewords-words.txt").readText().trimEnd().split('\n'),
            decodeRegions(File(assets, "whatfreewords-regions.bin").readBytes()),
        )
    }

    @Test fun `matches published addresses`() {
        assertEquals("filled.count.soap", w3w.latLngToWords(51.520847, -0.195521))
        assertEquals("index.home.raft", w3w.latLngToWords(51.521251, -0.203586))
        assertEquals("joyful.nail.harmonica", w3w.latLngToWords(37.234328, -115.806657))
    }

    @Test fun `null off the grid`() {
        assertNull(w3w.latLngToWords(91.0, 0.0))
    }
}
