package app.parchment.components.guidance

import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.parchment.components.settings.SettingsRow
import app.parchment.components.ui.LucideIcon
import app.parchment.lib.i18n.Translate
import app.parchment.services.guidance.LiveUpdates

/** A row sending the user to turn Live Updates back on; null while they're on or below API 36. Rechecked on resume. */
@Composable
fun rememberLiveUpdatesRow(t: Translate): SettingsRow? {
    val context = LocalContext.current
    var off by remember { mutableStateOf(LiveUpdates.off(context)) }
    LifecycleResumeEffect(Unit) {
        off = LiveUpdates.off(context)
        onPauseOrDispose {}
    }
    if (!off) return null
    val open = { LiveUpdates.openSettings(context) }
    return SettingsRow(
        headline = t("guidance.settings.liveUpdates"),
        supporting = t("guidance.settings.liveUpdatesOff"),
        leading = { LucideIcon("BellRing", 20.dp) },
        trailing = { TextButton(onClick = open) { Text(t("guidance.settings.liveUpdatesTurnOn")) } },
        onClick = open,
    )
}
