package app.parchment.lib.library

/** The icons a saved station or stop wears, stamped from its category (`place-icon.ts`). */
private val STOP_ICONS = setOf("bus", "rail", "rail-light", "rail-metro", "ferry", "Bus", "TrainFront", "TramFront", "Ship")

fun isSavedStopIcon(icon: String): Boolean = icon in STOP_ICONS
