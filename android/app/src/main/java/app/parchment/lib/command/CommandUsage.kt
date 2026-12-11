package app.parchment.lib.command

import kotlinx.serialization.Serializable

/** One run of a command, as the web stores it in `parchment-command-uses`. */
@Serializable
data class CommandUse(val id: String, val at: Long)

const val COMMAND_USE_LIMIT = 20
const val SUGGESTED_COMMAND_LIMIT = 5
private const val DAY_MS = 86_400_000.0

fun recordCommandUse(uses: List<CommandUse>, id: String, now: Long): List<CommandUse> =
    (uses + CommandUse(id, now)).takeLast(COMMAND_USE_LIMIT)

/** Each use counts 1 on the day it happened, ½ a day later, ⅓ after two, and so on. */
fun commandWeights(uses: List<CommandUse>, now: Long): Map<String, Double> {
    val weights = mutableMapOf<String, Double>()
    for ((id, at) in uses) {
        val ageDays = maxOf(0L, now - at) / DAY_MS
        weights[id] = (weights[id] ?: 0.0) + 1 / (1 + ageDays)
    }
    return weights
}

fun <T> suggestCommands(commands: List<T>, uses: List<CommandUse>, now: Long, limit: Int = SUGGESTED_COMMAND_LIMIT, id: (T) -> String): List<T> {
    val weights = commandWeights(uses, now)
    return commands
        .filter { id(it) in weights }
        .sortedByDescending { weights.getValue(id(it)) }
        .take(limit)
}
