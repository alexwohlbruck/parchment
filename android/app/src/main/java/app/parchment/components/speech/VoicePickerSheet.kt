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
import app.parchment.lib.speech.DeviceVoice
import app.parchment.lib.speech.VoiceQuality
import app.parchment.lib.speech.VoiceSource
import app.parchment.lib.speech.automaticVoice
import app.parchment.lib.speech.voiceGroups
import app.parchment.services.speech.SpeechVoice
import java.util.Locale

/**
 * The web's `VoicePicker`: Automatic, a way to get better voices, the phone's voices by how natural they sound, then the
 * server's. A row picks it; its play button tries it first.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoicePickerSheet(
    locale: String,
    deviceVoices: List<DeviceVoice>,
    onlineVoices: List<SpeechVoice>,
    selected: VoiceSource?,
    onSelect: (VoiceSource?) -> Unit,
    onPreview: (VoiceSource?) -> Unit,
    onGetMore: () -> Unit,
    onDismiss: () -> Unit,
) {
    val t = rememberTranslate()
    val automatic = automaticVoice(deviceVoices, locale)
    val groups = voiceGroups(deviceVoices, locale)
    val numbers = groups.flatMap { it.second }.withIndex().associate { (index, voice) -> voice.id to index + 1 }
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
            val automaticCaption = automatic?.let { t("guidance.settings.voice.automaticUses", mapOf("voice" to voiceName(it, numbers, t))) }
                ?: t("guidance.settings.voice.automaticOnline")
            SettingsSection(
                listOf(
                    voiceRow(t("guidance.settings.speechAutomatic"), automaticCaption, selected == null, t, { onSelect(null) }) { onPreview(null) },
                    SettingsRow(
                        headline = t("guidance.settings.voice.getMore"),
                        supporting = t("guidance.settings.voice.getMoreDescription"),
                        leading = { LucideIcon("Download", 20.dp) },
                        onClick = onGetMore,
                    ),
                ),
            )
            groups.forEach { (quality, voices) ->
                SettingsSection(
                    title = t("guidance.settings.voice.qualities.${quality.key}"),
                    rows = voices.map { voice ->
                        val source = VoiceSource.Device(voice.id)
                        voiceRow(voiceName(voice, numbers, t), region(voice.language), selected == source, t, { onSelect(source) }) { onPreview(source) }
                    },
                )
            }
            if (onlineVoices.isNotEmpty()) {
                SettingsSection(
                    title = t("guidance.settings.voice.online"),
                    rows = onlineVoices.sortedBy { it.name }.map { voice ->
                        val source = VoiceSource.Cloud(voice.id)
                        voiceRow(voice.name, caption(voice, t), selected == source, t, { onSelect(source) }) { onPreview(source) }
                    },
                    footer = t("guidance.settings.voice.onlineCaption"),
                )
            }
        }
    }
}

private val VoiceQuality.key: String
    get() = when (this) {
        VoiceQuality.MOST_NATURAL -> "mostNatural"
        VoiceQuality.NATURAL -> "natural"
        VoiceQuality.BASIC -> "basic"
    }

/** Engine voice names are ids like "en-us-x-tpf-local", so voices are numbered in the order they are listed. */
private fun voiceName(voice: DeviceVoice, numbers: Map<String, Int>, t: Translate) =
    t("guidance.settings.voice.numbered", mapOf("number" to (numbers[voice.id] ?: 1).toString()))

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

private fun region(language: String): String? = Locale.forLanguageTag(language).displayCountry.ifEmpty { null }

/** "United States · Female": the voice's region and, when known, its gender. */
private fun caption(voice: SpeechVoice, t: Translate): String? = listOfNotNull(
    region(voice.language),
    voice.gender?.takeIf { it == "female" || it == "male" }?.let { t("guidance.settings.voice.genders.$it") },
).joinToString(" · ").ifEmpty { null }
