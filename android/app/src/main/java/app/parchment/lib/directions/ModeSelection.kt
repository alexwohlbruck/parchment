package app.parchment.lib.directions

import app.parchment.types.SelectedMode

// The web's lib/directions/mode-selection.ts.

/** The modes a rider can pick on their own or in combination, in display order. */
val PICKABLE_MODES = listOf(SelectedMode.WALKING, SelectedMode.BIKING, SelectedMode.TRANSIT, SelectedMode.DRIVING)

private val TOKENS = mapOf(
    SelectedMode.WALKING to emptyList(),
    SelectedMode.BIKING to listOf("biking", "bikeshare"),
    SelectedMode.TRANSIT to listOf("transit"),
    SelectedMode.DRIVING to listOf("driving"),
)

/** The selection after tapping one mode: on if it was off, off if it was on. None means every mode. */
fun toggleMode(selection: List<String>, mode: String): List<String> {
    val next = if (mode in selection) selection - mode else selection + mode
    return PICKABLE_MODES.filter { it in next }
}

/** One mode is planned as itself; several, or none, as every mode. */
fun plannedMode(selection: List<String>): String = if (selection.size == 1) selection.first() else SelectedMode.MULTI

/** The standing exclusions minus the picked modes' tokens, plus every unpicked mode's tokens, for a mix of two or more. */
fun excludedFor(selection: List<String>, standing: List<String>): List<String> {
    if (selection.size < 2) return standing
    val picked = selection.flatMap { TOKENS[it].orEmpty() }.toSet()
    val unpicked = PICKABLE_MODES.filter { it !in selection }.flatMap { TOKENS[it].orEmpty() }
    return (standing.filter { it !in picked } + unpicked).distinct()
}

/** Walking to and from a ride always fits; walking the whole way needs walking picked. */
fun fitsSelection(selection: List<String>, modes: List<String>): Boolean {
    if (selection.size < 2 || SelectedMode.WALKING in selection) return true
    return modes.any { it != "walking" }
}

/** The modes picked, from the stored mode and mix: a mix of two or more wins, else the one mode, else none (all). */
fun modeSelection(selectedMode: String, modeMix: List<String>): List<String> = when {
    modeMix.size > 1 -> modeMix
    selectedMode in PICKABLE_MODES -> listOf(selectedMode)
    else -> emptyList()
}
