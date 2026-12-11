import AVFoundation

/// The voices `AVSpeechSynthesizer` can use on this device. Siri voices are never offered to apps; novelty and
/// Personal Voice are left out of guidance.
enum DeviceVoices {
    static func installed() -> [DeviceVoice] {
        let voices = AVSpeechSynthesisVoice.speechVoices().filter {
            !$0.voiceTraits.contains(.isNoveltyVoice) && !$0.voiceTraits.contains(.isPersonalVoice)
        }
        let systemDefaults = Set(voices.map(\.language)).compactMap { AVSpeechSynthesisVoice(language: $0)?.identifier }
        return voices.map { voice in
            DeviceVoice(id: voice.identifier, name: voice.name, language: voice.language, quality: quality(voice.quality),
                        isSystemDefault: systemDefaults.contains(voice.identifier))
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
