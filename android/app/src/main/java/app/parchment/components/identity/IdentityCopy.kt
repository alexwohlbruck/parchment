package app.parchment.components.identity

import android.content.res.Resources
import app.parchment.R
import app.parchment.lib.i18n.t
import app.parchment.services.identity.UnlockException
import app.parchment.services.identity.UnlockProblem
import app.parchment.stores.identity.RestoreProblem
import app.parchment.stores.identity.RestoreResult

/** A passkey unlock's own message, or null for the caller's fallback. */
fun unlockErrorMessage(error: Throwable, resources: Resources): String? = when ((error as? UnlockException)?.problem) {
    UnlockProblem.NoPrfOutput -> resources.getString(R.string.settings__identity__recoveryKey__import__noPrfOutput)
    UnlockProblem.NoSlotForPasskey -> resources.getString(R.string.settings__identity__recoveryKey__import__noSlotForPasskey)
    else -> null
}

fun restoreErrorMessage(result: RestoreResult, resources: Resources): String? = when (result.problem) {
    null -> null
    RestoreProblem.UnknownWord -> resources.t(R.string.settings__identity__recoveryKey__import__unknownWord, mapOf("word" to result.word.orEmpty()))
    RestoreProblem.WordCount -> resources.getString(R.string.settings__identity__recoveryKey__import__wordCount)
    RestoreProblem.Checksum -> resources.getString(R.string.settings__identity__recoveryKey__import__wrongOrder)
    RestoreProblem.OldKey -> resources.getString(R.string.settings__identity__recoveryKey__import__oldKey)
    RestoreProblem.Mismatch -> resources.getString(R.string.settings__identity__recoveryKey__import__invalidKey)
    RestoreProblem.Failed -> resources.getString(R.string.settings__identity__recoveryKey__import__failed)
}
