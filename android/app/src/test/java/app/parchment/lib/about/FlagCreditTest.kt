package app.parchment.lib.about

import org.junit.Assert.assertEquals
import org.junit.Test

class FlagCreditTest {
    private val city = FlagCredit(
        "Q1414813", "Flag of New York City", "Zscout370", "CC BY-SA 3.0",
        "https://creativecommons.org/licenses/by-sa/3.0/", "https://commons.wikimedia.org/wiki/File:Flag_of_New_York_City.svg",
    )
    private fun row(author: String = city.author, source: String = city.source) =
        """{"key":"${city.key}","title":"${city.title}","author":"$author","license":"${city.license}","licenseUrl":"${city.licenseUrl}","source":"$source","changes":"Scaled"}"""

    @Test
    fun readsTheListAndLeavesOutWhatCannotBeCreditedOrLinked() {
        val body = """{"credits":[${row()},${row(author = " ")},${row(source = "javascript:alert(1)")},{"key":"US"}]}"""
        assertEquals(listOf(city), FlagCredit.parse(body))
    }

    @Test
    fun isEmptyForAnAnswerOfAnotherKind() {
        listOf("", "Not found", "[]", "{}", """{"credits":"none"}""").forEach { assertEquals(it, emptyList<FlagCredit>(), FlagCredit.parse(it)) }
    }
}
