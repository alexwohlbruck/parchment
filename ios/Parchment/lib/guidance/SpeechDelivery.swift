import Foundation

/// A prompt ready for the speech player.
nonisolated struct Utterance: Equatable, Sendable {
    var text: String
    var rate: Double
    /// Dropped from the queue once it has waited this long.
    var maxAgeSec: Double
    /// Interrupts what is playing and fires a haptic.
    var urgent: Bool
    var isAlert: Bool
}

/// The web's `lib/guidance/speech-delivery.ts`: whether a prompt is spoken, how fast, and how long it may wait.
nonisolated enum SpeechDelivery {
    /// Below this speed, m/s, there is no telling how long the traveller has before the next maneuver.
    private static let movingSpeed = 0.5
    private static let minPlaybackSec = 8.0
    private static let maxPlaybackSec = 30.0
    private static let playbackMarginSec = 3.0
    private static let minAgeSec = 0.5

    static func isSpoken(_ sound: SoundMode, _ announcement: Announcement) -> Bool {
        if sound == .silent { return false }
        return sound != .alerts || announcement.isAlert
    }

    /// A prompt the voice keeps quiet is read by the screen reader instead, so it's heard once either way.
    static func isAnnounced(_ sound: SoundMode, _ announcement: Announcement, screenReader: Bool) -> Bool {
        screenReader && !isSpoken(sound, announcement)
    }

    static func isUrgent(_ announcement: Announcement) -> Bool {
        announcement.maneuver?.phase == .now
    }

    /// Seconds the announcement has before the maneuver it must not talk over: its own turn for an early prompt,
    /// otherwise the next step ahead. Nil when unknown.
    static func windowSec(_ announcement: Announcement, steps: [NavStep], s: Double, speed: Double, adaptive: Bool) -> Double? {
        let maneuver = announcement.maneuver
        let after = maneuver?.step.startDistance ?? s
        let deadline = if let maneuver, maneuver.phase != .now {
            maneuver.step.startDistance
        } else {
            steps.first { $0.startDistance > after + 1 }?.startDistance
        }
        guard adaptive, let deadline, speed > movingSpeed else { return nil }
        return (deadline - s) / speed
    }

    /// The rate to speak `text` at, and how stale it may get in the queue before it is dropped.
    static func delivery(_ text: String, baseRate: Double, availableSec: Double? = nil) -> (rate: Double, maxAgeSec: Double) {
        let rate = SpeechRate.navigationRate(text, baseRate: baseRate, availableSec: availableSec)
        let budget = min(maxPlaybackSec, max(minPlaybackSec, SpeechRate.durationSec(text, rate: rate) + playbackMarginSec))
        guard let availableSec, availableSec != 0, !availableSec.isNaN else { return (rate, budget) }
        return (rate, max(minAgeSec, min(budget, availableSec)))
    }

    /// What to say for an announcement due now, or nil when the sound mode for `travelMode` keeps it quiet.
    static func utterance(
        _ announcement: Announcement,
        text: String,
        travelMode: String,
        steps: [NavStep],
        s: Double,
        speed: Double,
        preferences: GuidancePreferences,
        speech: SpeechPreferences
    ) -> Utterance? {
        guard isSpoken(preferences.soundMode(for: travelMode), announcement) else { return nil }
        let available = windowSec(announcement, steps: steps, s: s, speed: speed, adaptive: preferences.adaptiveSpeech)
        let (rate, maxAgeSec) = delivery(text, baseRate: speech.rate, availableSec: available)
        return Utterance(text: text, rate: rate, maxAgeSec: maxAgeSec, urgent: isUrgent(announcement), isAlert: announcement.isAlert)
    }
}
