import Foundation
import Observation

/// Turn-by-turn and voice settings on this device (`guidance-preferences`, `speech-preferences`), in the shape 11b
/// syncs as `navigation.guidance` and `navigation.speech`.
@Observable
final class GuidanceSettingsStore {
    static let shared = GuidanceSettingsStore()

    private enum Key {
        static let guidance = "guidance-preferences"
        static let speech = "speech-preferences"
        static let muted = "guidance-muted-sound"
    }

    var guidance: GuidancePreferences { didSet { save(guidance.json, Key.guidance) } }
    var speech: SpeechPreferences { didSet { save(speech.json, Key.speech) } }
    /// What each mode played before Mute, so Unmute puts it back.
    @ObservationIgnored private var beforeMute: [String: String]

    @ObservationIgnored private let defaults: UserDefaults

    init(defaults: UserDefaults = .standard) {
        self.defaults = defaults
        let read = { (key: String) in defaults.data(forKey: key).flatMap { try? JSONDecoder().decode(JSONValue.self, from: $0) } }
        guidance = GuidancePreferences.merge(read(Key.guidance))
        speech = SpeechPreferences.merge(read(Key.speech))
        beforeMute = defaults.dictionary(forKey: Key.muted) as? [String: String] ?? [:]
    }

    private func save(_ value: JSONValue, _ key: String) {
        defaults.set(try? JSONEncoder().encode(value), forKey: key)
    }

    func soundMode(_ mode: String) -> SoundMode { guidance.soundMode(for: mode) }

    func cycleSound(_ mode: String) { guidance.cycleSoundMode(for: mode) }

    /// Mute and Unmute on the lock screen: silent, then back to what the mode played before.
    func toggleMute(_ mode: String) {
        let key = TravelMode.canonical(mode)
        if soundMode(mode) == .silent {
            guidance.setSoundMode(beforeMute[key].flatMap(SoundMode.init(rawValue:)) ?? GuidancePreferences().soundMode(for: mode), for: mode)
            beforeMute[key] = nil
        } else {
            beforeMute[key] = soundMode(mode).rawValue
            guidance.setSoundMode(.silent, for: mode)
        }
        defaults.set(beforeMute, forKey: Key.muted)
    }
}
