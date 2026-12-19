package app.parchment.lib.locationhistory

// The shared background location flow's step choice (18d): only the steps still undecided run, each at most once per
// turn-on, with Play's disclosure right before the background request.

enum class BackgroundReason { Recording, Sharing }

/** Where the flow left things: on, or what's missing for the caller to say inline. */
enum class BackgroundOutcome { Granted, NeedsAlways, NeedsPrecise, Denied, Cancelled }

/** A permission's state: granted, still askable, or refused for good (only Settings can change it). */
enum class Ask { Granted, Askable, Refused }

data class BackgroundLocationState(
    val foreground: Ask,
    /** Fine location; false with [foreground] granted means approximate only. */
    val precise: Boolean,
    val background: Ask,
    val disclosureShown: Boolean,
    val motion: Ask,
    /** Null below Android 13, where notifications need no runtime grant. */
    val notifications: Ask?,
)

sealed interface BackgroundStep {
    data object Foreground : BackgroundStep
    data object Precise : BackgroundStep
    data object Disclosure : BackgroundStep
    data object Background : BackgroundStep
    data object Motion : BackgroundStep
    data object Notifications : BackgroundStep
    data class Finish(val outcome: BackgroundOutcome) : BackgroundStep
}

object BackgroundLocationSteps {
    fun next(state: BackgroundLocationState, tried: Set<BackgroundStep>, reason: BackgroundReason): BackgroundStep {
        fun ask(step: BackgroundStep, ask: Ask, otherwise: BackgroundOutcome): BackgroundStep? = when {
            ask == Ask.Granted -> null
            ask == Ask.Refused || step in tried -> BackgroundStep.Finish(otherwise)
            else -> step
        }
        ask(BackgroundStep.Foreground, state.foreground, BackgroundOutcome.Denied)?.let { return it }
        if (reason == BackgroundReason.Recording && !state.precise) {
            return if (BackgroundStep.Precise in tried) BackgroundStep.Finish(BackgroundOutcome.NeedsPrecise) else BackgroundStep.Precise
        }
        if (state.background != Ask.Granted && !state.disclosureShown && BackgroundStep.Disclosure !in tried && state.background == Ask.Askable) {
            return BackgroundStep.Disclosure
        }
        ask(BackgroundStep.Background, state.background, BackgroundOutcome.NeedsAlways)?.let { return it }
        if (reason == BackgroundReason.Recording && state.motion == Ask.Askable && BackgroundStep.Motion !in tried) return BackgroundStep.Motion
        if (state.notifications == Ask.Askable && BackgroundStep.Notifications !in tried) return BackgroundStep.Notifications
        return BackgroundStep.Finish(BackgroundOutcome.Granted)
    }
}
