package app.parchment.lib.transit

import org.junit.Assert.assertEquals
import org.junit.Test

class TransitClassGroupsTest {
    @Test
    fun `expands the four filters into every Portolan class`() {
        val visibility = classVisibilityFor(
            mapOf(TransitClassGroup.Rail to false, TransitClassGroup.Bus to true, TransitClassGroup.Ferry to true, TransitClassGroup.Other to false),
        )
        assertEquals(PORTOLAN_CLASSES.toSet(), visibility.keys)
        assertEquals(false, visibility["metro"])
        assertEquals(false, visibility["cable"])
        assertEquals(true, visibility["bus"])
        assertEquals(true, visibility["ferry"])
        assertEquals(false, visibility["aerial"])
    }

    @Test
    fun `other takes every class the rest don't claim`() {
        assertEquals(listOf("aerial"), TransitClassGroup.Other.members)
        assertEquals("portolan:class:rail", TransitClassGroup.Rail.rowId)
    }
}
