package app.parchment.lib.guidance

// From the web's lib/guidance/guidance-layout.ts.

/** Waiting for or riding a vehicle: there are no turns to show. Takes the transit stage's kind, null with no transit. */
fun isAboard(stageKind: String?): Boolean = stageKind != null && stageKind != "to-stop"

/** Closing a panel opened from the menu goes back to the menu; anything else closes outright. */
fun <P> panelAfterClose(current: P?, openedFrom: P?, menu: P): P? =
    if (current != menu && openedFrom == menu) menu else null
