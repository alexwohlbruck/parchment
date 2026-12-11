package app.parchment.lib.command

import org.junit.Assert.assertEquals
import org.junit.Test

/** The web's `command-usage.test.ts`, case for case. */
class CommandUsageTest {
    private val day = 86_400_000L
    private val now = 100 * day

    @Test fun keepsOnlyTheMostRecentUses() {
        var uses = emptyList<CommandUse>()
        repeat(COMMAND_USE_LIMIT + 5) { uses = recordCommandUse(uses, "c$it", it.toLong()) }
        assertEquals(COMMAND_USE_LIMIT, uses.size)
        assertEquals("c5", uses.first().id)
        assertEquals("c${COMMAND_USE_LIMIT + 4}", uses.last().id)
    }

    @Test fun sumsUsesDiscountingEachByItsAgeInDays() {
        val weights = commandWeights(listOf(CommandUse("a", now), CommandUse("a", now - day), CommandUse("b", now - 3 * day)), now)
        assertEquals(1.5, weights.getValue("a"), 1e-9)
        assertEquals(0.25, weights.getValue("b"), 1e-9)
    }

    private val commands = listOf("theme", "goto", "terrain", "labels")

    @Test fun ranksByWeightAndLeavesOutCommandsNeverUsed() {
        val uses = listOf(CommandUse("goto", now - 10 * day), CommandUse("theme", now))
        assertEquals(listOf("theme", "goto"), suggestCommands(commands, uses, now) { it })
    }

    @Test fun letsFrequentUseOutweighASingleRecentOne() {
        val uses = List(4) { CommandUse("labels", now - 2 * day) } + CommandUse("terrain", now)
        assertEquals("labels", suggestCommands(commands, uses, now) { it }.first())
    }

    @Test fun stopsAtTheLimit() {
        assertEquals(2, suggestCommands(commands, commands.map { CommandUse(it, now) }, now, limit = 2) { it }.size)
    }

    @Test fun ignoresUsesOfCommandsNotOffered() {
        assertEquals(emptyList<String>(), suggestCommands(commands, listOf(CommandUse("gone", now)), now) { it })
    }
}
