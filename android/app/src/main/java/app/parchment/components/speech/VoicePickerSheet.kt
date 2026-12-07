package app.parchment.components.speech

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.parchment.components.settings.SettingsRow
import app.parchment.components.settings.SettingsSection
import app.parchment.components.ui.LucideIcon
import app.parchment.lib.i18n.Translate
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.services.speech.SpeechVoice
import java.util.Locale

/** The web's `VoicePicker`: Automatic, then each voice for the app's language. A row picks it; its play button tries it first. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoicePickerSheet(
    voices: List<SpeechVoice>,
    selected: String?,
    onSelect: (String?) -> Unit,
    onPreview: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val t = rememberTranslate()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(t("guidance.settings.speechVoice"), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
                Text(t("guidance.settings.voice.pickerDescription"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val automatic = voiceRow(t("guidance.settings.speechAutomatic"), t("guidance.settings.voice.automaticCaption"), selected == null, t, { onSelect(null) }) { onPreview(null) }
            val rows = voices.sortedBy { it.name }.map { voice ->
                voiceRow(voice.name, caption(voice, t), voice.id == selected, t, { onSelect(voice.id) }) { onPreview(voice.id) }
            }
            SettingsSection(listOf(automatic) + rows)
        }
    }
}

private fun voiceRow(name: String, caption: String?, selected: Boolean, t: Translate, onSelect: () -> Unit, onPreview: () -> Unit) = SettingsRow(
    headline = name,
    supporting = caption,
    leading = { RadioButton(selected = selected, onClick = null) },
    trailing = {
        val listen = t("guidance.settings.speechPreview")
        IconButton(onClick = onPreview, modifier = Modifier.semantics { contentDescription = listen }) { LucideIcon("Play", 18.dp) }
    },
    onClick = onSelect,
)

/** "United States · Female": the voice's region and, when known, its gender. */
private fun caption(voice: SpeechVoice, t: Translate): String? = listOfNotNull(
    Locale.forLanguageTag(voice.language).displayCountry.ifEmpty { null },
    voice.gender?.takeIf { it == "female" || it == "male" }?.let { t("guidance.settings.voice.genders.$it") },
).joinToString(" · ").ifEmpty { null }
