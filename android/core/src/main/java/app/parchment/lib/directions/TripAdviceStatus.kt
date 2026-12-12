package app.parchment.lib.directions

import app.parchment.lib.i18n.Translate
import app.parchment.lib.transit.Reach
import java.time.Instant
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max

// The web's lib/directions/trip-advice-status.ts: advice as one line, a word to act on and the facts behind it.

/** The trip page has the walk-vs-train race and the board; a result row has neither. */
enum class AdviceSurface { Header, Card }

/** How a word is painted: [Hurry] amber, [Run] orange, [Muted] for a miss or nothing catchable, [Doubt] amber for "may not run". */
enum class AdviceTone { Plain, Hurry, Run, Muted, Miss, Doubt, Cancelled }

data class AdviceStatus(val kind: AdviceKind?, val word: String?, val tone: AdviceTone, val details: List<String>)

/** Writes advice in the rider's words; [clock] is the compact clock the trip page uses. */
class AdviceWriter(private val t: Translate, private val clock: (Instant) -> String) {
    private fun time(ms: Double) = clock(Instant.ofEpochMilli(ms.toLong()))
    private fun s(key: String, args: Map<String, String> = emptyMap()) = t("directions.advice.status.$key", args)

    fun crossover(crossover: Crossover): String =
        t("directions.advice.crossover", mapOf("mode" to t("directions.advice.modes.${crossover.mode}"), "time" to time(crossover.atMs)))

    private fun spare(race: Race, surface: AdviceSurface): String {
        if (race.spareMs < 0) {
            val short = max(1, ceil(-race.spareMs / 60_000).toInt()).toString()
            return if (surface == AdviceSurface.Header && race.runFactor != null) s("shortWalking", mapOf("minutes" to short)) else s("short", mapOf("minutes" to short))
        }
        val spare = floor(race.spareMs / 60_000).toInt()
        return if (spare < 1) s("spareNone") else s("spare", mapOf("minutes" to spare.toString()))
    }

    private fun word(state: AdviceState, now: Double): String? = when (state) {
        is AdviceState.By -> when {
            state.future -> s("leaveAt", mapOf("time" to time(state.leaveByMs)))
            floor((state.leaveByMs - now) / 60_000) < 1 -> t("directions.advice.short.leave")
            else -> s("leaveIn", mapOf("minutes" to floor((state.leaveByMs - now) / 60_000).toInt().toString()))
        }
        is AdviceState.Frequent -> s("every", mapOf("minutes" to state.everyMin.toString()))
        is AdviceState.Missed -> t("directions.advice.short.${if (state.left) "missed" else "tooFar"}")
        AdviceState.Gone -> s("gone")
        else -> t("directions.advice.short.${state.kind.key}")
    }

    private fun details(state: AdviceState, surface: AdviceSurface): List<String> {
        val header = surface == AdviceSurface.Header
        fun next(later: Int?) = later?.let { listOf(s("next", mapOf("minutes" to it.toString()))) }.orEmpty()
        return when (state) {
            is AdviceState.Leave -> (if (header) listOf(spare(state.race, surface)) else emptyList()) + next(state.nextLaterMin)
            is AdviceState.Hurry -> listOf(if (header) spare(state.race, surface) else time(state.race.departAtMs)) + next(state.next?.laterMin)
            is AdviceState.Run -> listOf(if (header) spare(state.race, surface) else time(state.race.departAtMs)) + next(state.next?.laterMin)
            is AdviceState.Missed -> listOf(if (header) s("nextAt", mapOf("time" to time(state.departAtMs))) else s("finding"))
            AdviceState.Gone -> listOf(s("finding"))
            else -> emptyList()
        }
    }

    /** One line of advice; a result row also carries a tight change, which the trip page shows on the change itself. */
    fun status(advice: TripAdvice, now: Double, surface: AdviceSurface): AdviceStatus? {
        val state = advice.state
        val lines = state?.let { details(it, surface) }.orEmpty().toMutableList()
        val said = state?.let { word(it, now) }
        val tight = advice.tight
        if (surface == AdviceSurface.Card && tight != null && state?.kind != AdviceKind.Missed && state?.kind != AdviceKind.Gone) {
            lines += s("change", mapOf("minutes" to tight.minutes.toString()))
        }
        if (said == null && lines.isEmpty()) return null
        return AdviceStatus(state?.kind, said, state?.let { adviceTone(it.kind) } ?: AdviceTone.Plain, lines)
    }

    /** The short word every surface uses for how reachable a run is; none when it's comfortable. */
    fun reachWord(reach: Reach): Pair<String, AdviceTone>? = when (reach) {
        Reach.Departed -> t("directions.advice.short.missed") to AdviceTone.Miss
        Reach.Unreachable -> t("directions.advice.short.tooFar") to AdviceTone.Miss
        Reach.Run -> t("directions.advice.short.run") to AdviceTone.Run
        Reach.Hurry -> t("directions.advice.short.hurry") to AdviceTone.Hurry
        Reach.Ok -> null
    }
}

fun adviceTone(kind: AdviceKind): AdviceTone = when (kind) {
    AdviceKind.Hurry -> AdviceTone.Hurry
    AdviceKind.Run -> AdviceTone.Run
    AdviceKind.Missed, AdviceKind.Gone -> AdviceTone.Muted
    else -> AdviceTone.Plain
}

/** The board's word for the planned run, matching the advice. */
fun adviceReach(state: AdviceState?): Reach = when (state) {
    is AdviceState.Hurry -> Reach.Hurry
    is AdviceState.Run -> Reach.Run
    is AdviceState.Missed -> if (state.left) Reach.Departed else Reach.Unreachable
    AdviceState.Gone -> Reach.Unreachable
    else -> Reach.Ok
}
