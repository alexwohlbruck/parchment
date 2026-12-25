package app.parchment.lib.car

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CarTitlesTest {
    @Test fun shortTitleHasNoVariants() {
        assertEquals(listOf("Starbucks"), carTitleVariants("  Starbucks "))
    }

    @Test fun longTitleKeepsItsStartAndEndsInAnEllipsis() {
        val variants = carTitleVariants("Starbucks & Coffee Roastery at the Old Mill Market")
        assertEquals("Starbucks & Coffee Roastery at the Old Mill Market", variants.first())
        variants.drop(1).forEach { assertTrue(it, it.startsWith("Starbucks") && it.endsWith("…")) }
        assertEquals(variants, variants.sortedByDescending { it.length })
    }

    @Test fun cutsOnAWordAndDropsADanglingJoiner() {
        assertEquals(listOf("Starbucks & Coffee", "Starbucks…"), carTitleVariants("Starbucks & Coffee", listOf(14)))
    }

    @Test fun cutsALongWordWhereNoSpaceFits() {
        assertEquals("Donaudampfsch…", carTitleVariants("Donaudampfschifffahrtsgesellschaft", listOf(14))[1])
    }

    @Test fun variantsFitTheirBudgets() {
        val variants = carTitleVariants("The Charlotte Mecklenburg Library, Main Branch on Tryon Street")
        CAR_TITLE_LIMITS.forEach { limit -> assertTrue("$limit: $variants", variants.any { it.length <= limit }) }
    }
}
