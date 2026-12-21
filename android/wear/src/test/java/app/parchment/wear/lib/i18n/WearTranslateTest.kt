package app.parchment.wear.lib.i18n

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class WearTranslateTest {
    private val t = RuntimeEnvironment.getApplication().translate()

    @Test
    fun hyphenatedKeysReadTheirGeneratedStrings() {
        assertEquals("Keep right", t("guidance.voice.maneuvers.keep-right"))
        assertEquals("Heading up", t("guidance.camera.modes.heading-up"))
    }

    @Test
    fun aMissingKeyReadsAsItself() {
        assertEquals("guidance.nothing-here", t("guidance.nothing-here"))
    }
}
