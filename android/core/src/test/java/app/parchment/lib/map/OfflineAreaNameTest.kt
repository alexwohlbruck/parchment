package app.parchment.lib.map

import app.parchment.lib.map.OfflineAreaName.Container
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OfflineAreaNameTest {
    @Test
    fun takesTheSmallestTownLikeAreaAroundTheCentre() {
        val containers = listOf(Container("Tompkins Square Park", "Park"), Container("Manhattan", "Borough"), Container("New York", "City"))
        assertEquals("Manhattan", OfflineAreaName.pick(containers, null, "New York", "NY"))
    }

    @Test
    fun fallsBackToTheAddressNeighbourhoodBeforeItsTown() {
        assertEquals("NoDa", OfflineAreaName.pick(listOf(Container("Mecklenburg County", "County")), "NoDa", "Charlotte", "NC"))
        assertEquals("Charlotte", OfflineAreaName.pick(emptyList(), "", "Charlotte", "NC"))
        assertNull(OfflineAreaName.pick(emptyList(), null, null, null))
    }

    @Test
    fun keepsAFreeName() {
        assertEquals("NoDa", OfflineAreaName.unique("NoDa", listOf("Charlotte"), "Dec 12"))
    }

    @Test
    fun datesANameAlreadyTaken() {
        assertEquals("Charlotte · Dec 12", OfflineAreaName.unique("Charlotte", listOf("Charlotte"), "Dec 12"))
        assertEquals("Charlotte · Dec 12 · 2", OfflineAreaName.unique("Charlotte", listOf("Charlotte", "Charlotte · Dec 12"), "Dec 12"))
    }
}
