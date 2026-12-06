package app.parchment.lib.place

import org.junit.Assert.assertEquals
import org.junit.Test

/** The open-location-code project's encoding.csv vectors, at the length the app uses. */
class PlusCodeTest {
    @Test fun `matches the reference encodings at length 10`() {
        val rows = javaClass.getResourceAsStream("/olc-encoding.csv")!!.bufferedReader().readLines()
            .filter { it.isNotBlank() && !it.startsWith("#") }
            .map { it.split(',') }
            .filter { it[4].toInt() == 10 }
        check(rows.isNotEmpty())
        for (row in rows) assertEquals(row.toString(), row[5], plusCode(row[0].toDouble(), row[1].toDouble()))
    }

    @Test fun `uptown Charlotte`() {
        assertEquals("867X65G3+CJ", plusCode(35.226004, -80.845956))
    }
}
