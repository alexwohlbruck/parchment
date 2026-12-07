package app.parchment.lib.guidance

import org.junit.Assert.assertEquals
import org.junit.Test

class SimulationScriptTest {
    @Test
    fun `each step runs over its span and the drive carries on around them`() {
        val script = SimulationScript.parse("pause:10-20, deviate:30-40, end:60")
        assertEquals(SimulationAction.Drive, script.actionAt(5.0))
        assertEquals(SimulationAction.Pause, script.actionAt(10.0))
        assertEquals(SimulationAction.Drive, script.actionAt(20.0))
        assertEquals(SimulationAction.Deviate, script.actionAt(35.0))
        assertEquals(SimulationAction.End, script.actionAt(600.0))
    }

    @Test
    fun `steps that don't read are skipped`() {
        val script = SimulationScript.parse("hover:1-2,pause:x-3,deviate:5,pause:0-4")
        assertEquals(SimulationAction.Pause, script.actionAt(1.0))
        assertEquals(SimulationAction.Drive, script.actionAt(5.0))
    }
}
