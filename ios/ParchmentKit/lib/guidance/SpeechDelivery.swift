import Foundation

/// A prompt ready for the speech player.
public nonisolated struct Utterance: Equatable, Sendable {
    public var text: String
    public var rate: Double
    /// Dropped from the queue once it has waited this long.
    public var maxAgeSec: Double
    /// Interrupts what is playing and fires a haptic.
    public var urgent: Bool
    public var isAlert: Bool

    public init(text: String, rate: Double, maxAgeSec: Double, urgent: Bool, isAlert: Bool) {
        self.text = text
        self.rate = rate
        self.maxAgeSec = maxAgeSec
        self.urgent = urgent
        self.isAlert = isAlert
    }
}

/// The web's `lib/guidance/speech-delivery.ts`: whether a prompt is spoken, how fast, and how long it may wait.
public nonisolated enum SpeechDelivery {
    /// Below this speed, m/s, there is no telling how long the traveller has before the next maneuver.
    private static let movingSpeed = 0.5
    private static let minPlaybackSec = 8.0
    private static let maxPlaybackSec = 30.0
    private static let playbackMarginSec = 3.0
    private static let minAgeSec = 0.5

    public static func isSpoken(_ sound: SoundMode, _ announcement: Announcement) -> Bool {
        if sound == .silent { return false }
        return sound != .alerts || announcement.isAlert
    }

    /// A prompt the voice keeps quiet is read by the screen reader instead, so it's heard once either way.
    public static func isAnnounced(_ sound: SoundMode, _ announcement: Announcement, screenReader: Bool) -> Bool {
        screenReader && !isSpoken(sound, announcement)
    }

    public static func isUrgent(_ announcement: Announcement) -> Bool {
        announcement.maneuver?.phase == .now
    }

    /// Seconds the announcement has before the maneuver it must not talk over: its own turn for an early prompt,
    /// otherwise the next step ahead. Nil when unknown.
    public static func windowSec(_ announcement: Announcement, steps: [NavStep], s: Double, speed: Double, adaptive: Bool) -> Double? {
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
    public static func delivery(_ text: String, baseRate: Double, availableSec: Double? = nil) -> (rate: Double, maxAgeSec: Double) {
        let rate = SpeechRate.navigationRate(text, baseRate: baseRate, availableSec: availableSec)
        let budget = min(maxPlaybackSec, max(minPlaybackSec, SpeechRate.durationSec(text, rate: rate) + playbackMarginSec))
        guard let availableSec, availableSec != 0, !availableSec.isNaN else { return (rate, budget) }
        return (rate, max(minAgeSec, min(budget, availableSec)))
    }
}
