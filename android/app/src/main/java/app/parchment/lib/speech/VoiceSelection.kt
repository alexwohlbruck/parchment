package app.parchment.lib.speech

import java.util.Locale

/** How natural a device voice sounds, from `Voice.getQuality()`. */
enum class VoiceQuality { MOST_NATURAL, NATURAL, BASIC }

private const val QUALITY_HIGH = 400
private const val QUALITY_VERY_HIGH = 500

/** A `TextToSpeech` voice, reduced to what choosing one needs. */
data class DeviceVoice(
    val id: String,
    val language: String,
    val quality: Int,
    val networkRequired: Boolean = false,
    val notInstalled: Boolean = false,
    val engineDefault: Boolean = false,
) {
    val tier: VoiceQuality
        get() = when {
            quality >= QUALITY_VERY_HIGH -> VoiceQuality.MOST_NATURAL
            quality >= QUALITY_HIGH -> VoiceQuality.NATURAL
            else -> VoiceQuality.BASIC
        }
}

/** Where a prompt's audio comes from. */
sealed interface VoiceSource {
    data class Device(val id: String) : VoiceSource

    /** The server voice, null for its default; the device voice still covers a miss. */
    data class Cloud(val id: String?) : VoiceSource
}

private fun normalized(language: String) = language.replace('_', '-').lowercase(Locale.ROOT)

private fun base(language: String) = normalized(language).substringBefore('-')

/** Local, installed voices that speak [language], best first: quality, the exact region, the engine's default, then id. */
fun rankedVoices(voices: List<DeviceVoice>, language: String): List<DeviceVoice> {
    val wanted = normalized(language)
    return voices
        .filter { !it.networkRequired && !it.notInstalled && base(it.language) == base(wanted) }
        .sortedWith(compareByDescending<DeviceVoice> { it.quality }.thenByDescending { normalized(it.language) == wanted }
            .thenByDescending { it.engineDefault }.thenBy { it.id })
}

/** The device voice Automatic uses, null when only basic ones are installed. */
fun automaticVoice(voices: List<DeviceVoice>, language: String): DeviceVoice? =
    rankedVoices(voices, language).firstOrNull { it.tier != VoiceQuality.BASIC }

/** The user's pick while it is installed, else the best natural device voice, else the server's. */
fun voiceSource(voices: List<DeviceVoice>, language: String, deviceChoice: String?, cloudChoice: String?): VoiceSource {
    if (deviceChoice != null && rankedVoices(voices, language).any { it.id == deviceChoice }) return VoiceSource.Device(deviceChoice)
    if (cloudChoice != null) return VoiceSource.Cloud(cloudChoice)
    return automaticVoice(voices, language)?.let { VoiceSource.Device(it.id) } ?: VoiceSource.Cloud(null)
}

/** The picker's sections, most natural first, empty ones left out. */
fun voiceGroups(voices: List<DeviceVoice>, language: String): List<Pair<VoiceQuality, List<DeviceVoice>>> =
    rankedVoices(voices, language).groupBy { it.tier }.toSortedMap().toList()

/** Google's engine has local neural voices; use it when the default engine has nothing natural and Google's is there. */
fun preferredEngine(defaultEngine: String?, installedEngines: List<String>, defaultHasNatural: Boolean): String? =
    if (!defaultHasNatural && defaultEngine != GOOGLE_TTS && GOOGLE_TTS in installedEngines) GOOGLE_TTS else defaultEngine

const val GOOGLE_TTS = "com.google.android.tts"
