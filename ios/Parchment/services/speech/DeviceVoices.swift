import AVFoundation

/// The voices `AVSpeechSynthesizer` can use on this device. Siri voices are never offered to apps; novelty and
/// Personal Voice are left out of guidance.
enum DeviceVoices {
    static func installed() -> [DeviceVoice] {
        AVSpeechSynthesisVoice.speechVoices().compactMap { voice in
            guard !voice.voiceTraits.contains(.isNoveltyVoice), !voice.voiceTraits.contains(.isPersonalVoice) else { return nil }
            return DeviceVoice(id: voice.identifier, name: voice.name, language: voice.language, quality: quality(voice.quality))
        }
    }

    private static func quality(_ quality: AVSpeechSynthesisVoiceQuality) -> VoiceQuality {
        switch quality {
        case .premium: .mostNatural
        case .enhanced: .natural
        default: .basic
        }
    }
}
