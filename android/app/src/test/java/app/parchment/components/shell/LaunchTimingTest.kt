package app.parchment.components.shell

import org.junit.Assert.assertEquals
import org.junit.Test

class LaunchTimingTest {
    @Test
    fun `writes a start on one line, and says when the system doesn't tell the tap`() {
        val about = listOf("1.0", "profile")
        val marks = listOf("app code" to 40L, "map shows" to 210L)
        assertEquals("T | 1.0 | profile | tap to process 95 | app code 40 | map shows 210", launchLine("T", about, 95, marks))
        assertEquals("T | 1.0 | profile | tap to process unknown | app code 40 | map shows 210", launchLine("T", about, null, marks))
    }
}
