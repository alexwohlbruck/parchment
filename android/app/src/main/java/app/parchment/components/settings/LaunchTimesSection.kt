package app.parchment.components.settings

import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import app.parchment.components.shell.LaunchTiming
import app.parchment.components.ui.copyText
import app.parchment.lib.i18n.rememberTranslate

/** The last ten starts, newest first, to copy into a report. */
@Composable
fun LaunchTimesSection() {
    val t = rememberTranslate()
    val context = LocalContext.current
    val starts = remember { LaunchTiming.starts(context).asReversed().joinToString("\n\n") }
    SettingsSection(
        title = t("settings.developer.launchTimes.title"),
        footer = t("settings.developer.launchTimes.description"),
        rows = listOf(
            SettingsRow(
                t("settings.developer.launchTimes.last"),
                trailing = { FilledTonalButton(onClick = { copyText(context, starts, t("settings.developer.launchTimes.copied")) }, enabled = starts.isNotEmpty()) { Text(t("general.copy")) } },
                below = { SelectionContainer { Text(starts.ifEmpty { t("settings.developer.launchTimes.none") }, style = MaterialTheme.typography.bodySmall) } },
            ),
        ),
    )
}
