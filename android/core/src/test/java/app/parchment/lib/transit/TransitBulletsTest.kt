package app.parchment.lib.transit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// The web's lib/transit/transit-bullets.test.ts: each fixture is a station's order as a real Portolan build wrote it.

private val FIXTURES = mapOf(
    "59 St-Columbus Circle" to listOf("A" to "0062CF", "C" to "0062CF", "B" to "EB6800", "D" to "EB6800", "1" to "D82233", "2" to "D82233"),
    "Clark/Lake" to listOf("Blue" to "00A1DE", "Brown" to "62361B", "Green" to "009B3A", "Orange" to "F9461C", "Pink" to "E27EA6", "Purple" to "522398"),
    "Tacubaya" to listOf("1" to "F94F8E", "7" to "E87511", "9" to "512826"),
    "Grand Central" to listOf(
        "Babylon Branch" to "00985F", "City Terminal Zone" to "4D5357",
        "Danbury" to "EE0034", "New Canaan" to "EE0034", "New Haven" to "EE0034",
        "Far Rockaway Branch" to "6E3219", "Harlem" to "0039A6",
        "Hempstead Branch" to "CE8E00", "Hudson" to "009B3A",
        "Long Beach Branch" to "FF6319", "Port Jefferson Branch" to "006EC7",
        "Port Washington Branch" to "C60C30", "Ronkonkoma Branch" to "A626AA",
        "West Hempstead Branch" to "00A1DE",
    ),
    "銀座" to listOf("丸ノ内線" to "f62e36", "日比谷線" to "b5b5ac", "銀座線" to "ff9500"),
)

/** The web test's seeded shuffle, so the same permutations are checked. */
private fun <T> shuffled(xs: List<T>, seed: Int): List<T> {
    val out = xs.toMutableList()
    var s = seed.toLong()
    for (i in out.size - 1 downTo 1) {
        s = (s * 1103515245 + 12345) and 0x7fffffff
        val j = (s % (i + 1)).toInt()
        out[i] = out[j].also { out[j] = out[i] }
    }
    return out
}

class TransitBulletsTest {
    private val bullet: (BulletRoute) -> BulletRoute = { it }

    @Test
    fun `bullet order matches what Portolan built`() {
        for ((station, order) in FIXTURES) {
            val routes = order.map { (label, color) -> BulletRoute(label, color) }
            for (seed in listOf(1, 2, 3, 7, 11)) {
                assertEquals(station, order.map { it.first }, orderBullets(shuffled(routes, seed), read = bullet).map { it.label })
            }
        }
    }

    @Test
    fun `a leading hash and mixed case do not split one colour`() {
        val got = orderBullets(listOf(BulletRoute("C", "#0062cf"), BulletRoute("1", "D82233"), BulletRoute("A", "0062CF")), read = bullet)
        assertEquals(listOf("A", "C", "1"), got.map { it.label })
    }

    @Test
    fun `routes with no colour form one group`() {
        assertEquals(listOf("2", "10", "B"), orderBullets(listOf(BulletRoute("10"), BulletRoute("B"), BulletRoute("2")), read = bullet).map { it.label })
    }

    private val policies = listOf(BulletRoute("B", "ff0000", 3, "b"), BulletRoute("10", "00ff00", 1, "j"), BulletRoute("2", "0000ff", id = "c"))

    @Test
    fun `feed order is the operator's own, absentees last`() {
        assertEquals(listOf("10", "B", "2"), orderBullets(policies, BulletOrder.Feed, bullet).map { it.label })
    }

    @Test
    fun `natural order puts numbers first and 2 before 10`() {
        assertEquals(listOf("2", "10", "B"), orderBullets(policies, BulletOrder.Natural, bullet).map { it.label })
    }

    @Test
    fun `equal keys fall back to the id`() {
        val same = listOf(BulletRoute("X", "aaaaaa", id = "z"), BulletRoute("X", "aaaaaa", id = "a"))
        assertEquals(listOf("a", "z"), orderBullets(same, read = bullet).map { it.id })
    }

    @Test
    fun `the comparators`() {
        assertTrue(naturalCmp("2", "10") < 0)
        assertTrue(naturalCmp("7", "A") < 0)
        assertTrue(naturalCmp("A", "B") < 0)
        assertTrue(naturalCmp("7X", "10") > 0)
        assertTrue(lettersFirstCmp("A", "1") < 0)
        assertTrue(lettersFirstCmp("1", "A") > 0)
        assertTrue(lettersFirstCmp("1", "2") < 0)
    }

    @Test
    fun `glyph colour follows the baker's luma, and a curated colour wins`() {
        assertEquals("#111111", bulletTextColor("FCCC0A"))
        assertEquals("#ffffff", bulletTextColor("0039A6"))
        assertTrue(bulletLuma("ffffff") > 160)
        assertEquals("#003300", bulletTextColor("FCCC0A", "#003300"))
        assertEquals("#111111", bulletTextColor("FCCC0A", "nonsense"))
        assertEquals("888888", bulletHex(null))
        assertEquals("888888", bulletHex("#abc"))
    }

    @Test
    fun `angular outlines are polygons and rectangular ones radii`() {
        val diamond = bulletGeometry(BulletShape.Diamond, compact = true, height = 22.0)
        assertTrue(diamond.clipped)
        assertEquals(31.0, diamond.minWidth, 0.0)
        val square = bulletGeometry(BulletShape.Square, compact = true, height = 22.0)
        assertNull(square.polygon)
        assertEquals(listOf(0.0, 0.0, 0.0, 0.0), square.corners)
        assertEquals(listOf(0.0, 9.4, 0.0, 0.0), bulletGeometry(BulletShape.Notch, compact = true, height = 22.0).corners)
        assertEquals(6.3, bulletGeometry(BulletShape.Rounded, compact = true, height = 22.0).corners[0], 0.0)
    }

    @Test
    fun `a circle stays round for two glyphs and becomes a pill for a word`() {
        assertTrue(bulletGeometry(BulletShape.Circle, compact = true, height = 22.0).corners.all { it.isInfinite() })
        assertEquals(5.5, bulletGeometry(BulletShape.Circle, compact = false, height = 22.0).corners[0], 0.0)
        assertTrue(isCompactBullet("7X"))
        assertTrue(!isCompactBullet("Blue"))
    }

    @Test
    fun `a triangle is taller and drops its glyphs`() {
        val tri = bulletGeometry(BulletShape.Triangle, compact = true, height = 22.0)
        assertEquals(25.0, tri.height, 0.0)
        assertNotEquals(0.0, tri.textShift)
        assertEquals(35.0, tri.minWidth, 0.0)
    }

    @Test
    fun `an unknown or missing shape is a circle`() {
        assertEquals(BulletShape.Circle, BulletShape.of("blob"))
        assertEquals(BulletShape.Circle, BulletShape.of(null))
        assertEquals(BulletShape.Notch, BulletShape.of("notch"))
    }

    @Test
    fun `routeHex adds a missing hash`() {
        assertEquals("#00933c", routeHex("00933c"))
        assertEquals("#00933C", routeHex("#00933C"))
    }

    @Test
    fun `labelNudge centres a lopsided glyph by its ink and drops the baseline half a capital`() {
        // A "4" whose ink sits 1 px right of its advance's centre, in a font with 7 px capitals.
        val nudge = labelNudge(advance = 8f, inkLeft = 1f, inkRight = 9f, capHeight = 7f)
        assertEquals(-1f, nudge.dx, 0f)
        assertEquals(3.5f, nudge.baseline, 0f)
    }
}
