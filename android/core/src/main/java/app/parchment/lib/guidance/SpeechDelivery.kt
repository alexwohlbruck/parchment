package app.parchment.lib.guidance

import kotlin.math.max
import kotlin.math.min

// The web's lib/guidance/speech-delivery.ts.

/** Below this speed, m/s, there is no telling how long the traveller has before the next maneuver. */
private const val MOVING_SPEED = 0.5
private const val MIN_PLAYBACK_MS = 8000.0
private const val MAX_PLAYBACK_MS = 30_000.0
private const val PLAYBACK_MARGIN_SEC = 3
private const val MIN_AGE_MS = 500.0

fun isSpoken(sound: SoundMode, announcement: Announcement): Boolean = when (sound) {
    SoundMode.Silent -> false
    SoundMode.Alerts -> announcement.isAlert
    SoundMode.All -> true
}

/** Urgent speech interrupts what is playing and is felt as well as heard. */
fun isUrgent(announcement: Announcement): Boolean =
    (announcement is Announcement.Hazard && announcement.hazard.severity == "high") ||
        (announcement is Announcement.Maneuver && announcement.phase == AnnouncementPhase.Now)

/**
 * Seconds the announcement has before the maneuver it must not talk over: its own turn for an early prompt,
 * otherwise the next step ahead. Null when unknown.
 */
fun speechWindow(announcement: Announcement, steps: List<NavStep>, s: Double, speed: Double, adaptive: Boolean): Double? {
    val maneuver = announcement as? Announcement.Maneuver
    val after = maneuver?.step?.startDistance ?: s
    val deadline = if (maneuver != null && maneuver.phase != AnnouncementPhase.Now) {
        maneuver.step.startDistance
    } else {
        steps.firstOrNull { it.startDistance > after + 1 }?.startDistance
    }
    return if (adaptive && deadline != null && speed > MOVING_SPEED) (deadline - s) / speed else null
}

data class SpeechDelivery(val rate: Double, val maxAgeMs: Double)

/** The rate to speak `text` at, and how stale it may get in the queue before it is dropped. */
fun speechDelivery(text: String, baseRate: Double, availableSeconds: Double? = null): SpeechDelivery {
    val rate = navigationSpeechRate(text, baseRate, availableSeconds)
    val playbackBudget = min(MAX_PLAYBACK_MS, max(MIN_PLAYBACK_MS, (speechDuration(text, rate) + PLAYBACK_MARGIN_SEC) * 1000))
    val window = availableSeconds?.takeIf { it != 0.0 && !it.isNaN() }
    val maxAgeMs = if (window != null) max(MIN_AGE_MS, min(playbackBudget, window * 1000)) else playbackBudget
    return SpeechDelivery(rate, maxAgeMs)
}
