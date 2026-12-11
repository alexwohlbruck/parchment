package app.parchment.lib.guidance

// Debug builds only: what the guidance simulator does when, so the off-route, signal-lost, waiting and arrival states
// can be shot on cue.

enum class SimulationAction { Drive, Pause, Deviate, End }

data class SimulationStep(val action: SimulationAction, val fromSec: Double, val untilSec: Double)

class SimulationScript(private val steps: List<SimulationStep>) {
    /** What to do [elapsedSec] into the drive: the first step covering it, else drive on. */
    fun actionAt(elapsedSec: Double): SimulationAction =
        steps.firstOrNull { elapsedSec >= it.fromSec && elapsedSec < it.untilSec }?.action ?: SimulationAction.Drive

    companion object {
        /**
         * Reads `pause:15-35,deviate:50-70,end:90`: an action and the seconds it runs between; `end` takes one time and
         * hurries to the destination from then on. Steps that don't read are skipped.
         */
        fun parse(text: String): SimulationScript = SimulationScript(
            text.split(',').mapNotNull { part ->
                val (name, span) = part.trim().split(':').takeIf { it.size == 2 } ?: return@mapNotNull null
                val action = SimulationAction.entries.find { it.name.equals(name, ignoreCase = true) } ?: return@mapNotNull null
                val times = span.split('-').map { it.trim().toDoubleOrNull() ?: return@mapNotNull null }
                val from = times.first()
                val until = if (action == SimulationAction.End) Double.POSITIVE_INFINITY else times.getOrNull(1) ?: return@mapNotNull null
                SimulationStep(action, from, until)
            },
        )
    }
}
