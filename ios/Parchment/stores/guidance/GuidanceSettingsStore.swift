import Foundation
import Observation
import ParchmentKit

/// Turn-by-turn and voice settings on this device (`guidance-preferences`, `speech-preferences`), in the shape 11b
/// syncs as `navigation.guidance` and `navigation.speech`.
@Observable
final class GuidanceSettingsStore {
    static let shared = GuidanceSettingsStore()

    private enum Key {
        static let guidance = "guidance-preferences"
        static let speech = "speech-preferences"
        static let muted = "guidance-muted-sound"
        static let deviceVoices = "speech-device-voices"
    }

    var guidance: GuidancePreferences { didSet { save(guidance.json, Key.guidance) } }
    var speech: SpeechPreferences { didSet { save(speech.json, Key.speech) } }
    /// The device voice picked per locale. Kept off `speech`, which syncs, since voice identifiers belong to one device.
    var deviceVoices: [String: String] { didSet { defaults.set(deviceVoices, forKey: Key.deviceVoices) } }
    /// What each mode played before Mute, so Unmute puts it back.
    @ObservationIgnored private var beforeMute: [String: String]

    @ObservationIgnored private let defaults: UserDefaults

    init(defaults: UserDefaults = .standard) {
        self.defaults = defaults
        let read = { (key: String) in defaults.data(forKey: key).flatMap { try? JSONDecoder().decode(JSONValue.self, from: $0) } }
        guidance = GuidancePreferences.merge(read(Key.guidance))
        speech = SpeechPreferences.merge(read(Key.speech))
        beforeMute = defaults.dictionary(forKey: Key.muted) as? [String: String] ?? [:]
        deviceVoices = defaults.dictionary(forKey: Key.deviceVoices) as? [String: String] ?? [:]
    }

    private func save(_ value: JSONValue, _ key: String) {
        defaults.set(try? JSONEncoder().encode(value), forKey: key)
    }

    func soundMode(_ mode: String) -> SoundMode { guidance.soundMode(for: mode) }

    /// Guidance's voice for `language`. Guidance asking is also the cue to fetch the natural voices on Wi-Fi.
    func voiceSource(_ language: String, installed: [DeviceVoice] = DeviceVoices.installed(),
                     neural: [NeuralVoice] = NeuralVoiceStore.shared.voices) -> VoiceSource {
        NeuralVoiceStore.shared.install()
        return VoiceSelection.source(installed, neural: neural, language: language, deviceChoice: deviceVoices[language],
                              cloudChoice: speech.voice(for: language))
    }

    /// Picks a voice for `language`: a neural or system voice on this device, a server voice, or Automatic when both
    /// are nil.
    func setVoice(_ language: String, device: String? = nil, cloud: String? = nil) {
        deviceVoices[language] = device
        speech.voices[language] = cloud
    }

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
