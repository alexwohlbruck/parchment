package app.parchment.lib.guidance

import app.parchment.lib.i18n.Translate
import org.junit.Assert.assertEquals
import org.junit.Test

class LineSequenceTest {
    private val then = Translate { _, args, _ -> "${args["lines"]}, then the ${args["line"]}" }

    @Test fun `names a single line on its own`() = assertEquals("A", lineSequence(listOf("A"), then))

    @Test fun `chains several lines in order`() = assertEquals("A, then the F, then the 7", lineSequence(listOf("A", "F", "7"), then))

    @Test fun `skips unnamed lines`() = assertEquals("F", lineSequence(listOf("", "F", ""), then))

    @Test fun `is empty with no named lines`() = assertEquals("", lineSequence(listOf(""), then))
}
