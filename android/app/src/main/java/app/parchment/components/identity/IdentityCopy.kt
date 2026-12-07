package app.parchment.components.identity

import android.content.res.Resources
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import app.parchment.R
import app.parchment.lib.color.PaletteHue
import app.parchment.lib.color.shade
import app.parchment.services.identity.UnlockException
import app.parchment.services.identity.UnlockProblem
import app.parchment.stores.identity.RestoreProblem
import app.parchment.stores.identity.RestoreResult

private val isDark @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.surface.luminance() < 0.5f

/** The amber warning colours the out-of-sync card and the words warning use. */
val WarningContainer: Color @Composable @ReadOnlyComposable get() = Color(PaletteHue.Amber.shade(if (isDark) 950 else 50))
val OnWarningContainer: Color @Composable @ReadOnlyComposable get() = Color(PaletteHue.Amber.shade(if (isDark) 100 else 900))

/** A passkey unlock's own message, or null for the caller's fallback. */
fun unlockErrorMessage(error: Throwable, resources: Resources): String? = when ((error as? UnlockException)?.problem) {
    UnlockProblem.NoPrfOutput -> resources.getString(R.string.settings_identity_recoveryKey_import_noPrfOutput)
    UnlockProblem.NoSlotForPasskey -> resources.getString(R.string.settings_identity_recoveryKey_import_noSlotForPasskey)
    else -> null
}

fun restoreErrorMessage(result: RestoreResult, resources: Resources): String? = when (result.problem) {
    null -> null
    RestoreProblem.UnknownWord -> resources.getString(R.string.settings_identity_recoveryKey_import_unknownWord, result.word.orEmpty())
    RestoreProblem.WordCount -> resources.getString(R.string.settings_identity_recoveryKey_import_wordCount)
    RestoreProblem.Checksum -> resources.getString(R.string.settings_identity_recoveryKey_import_wrongOrder)
    RestoreProblem.OldKey -> resources.getString(R.string.settings_identity_recoveryKey_import_oldKey)
    RestoreProblem.Mismatch -> resources.getString(R.string.settings_identity_recoveryKey_import_invalidKey)
    RestoreProblem.Failed -> resources.getString(R.string.settings_identity_recoveryKey_import_failed)
}
