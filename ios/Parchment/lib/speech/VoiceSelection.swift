import Foundation

/// How natural a device voice sounds: `AVSpeechSynthesisVoiceQuality` default, enhanced and premium.
nonisolated enum VoiceQuality: Int, Comparable, CaseIterable, Sendable {
    case basic = 1
    case natural
    case mostNatural

    static func < (lhs: Self, rhs: Self) -> Bool { lhs.rawValue < rhs.rawValue }
}

/// A voice installed on the device.
nonisolated struct DeviceVoice: Equatable, Identifiable, Sendable {
    var id: String
    var name: String
    var language: String
    var quality: VoiceQuality
    /// The language's system voice, which the user picked in Settings or Apple ships as the default.
    var isSystemDefault = false
}

/// One of the app's own neural voices, run on the device once its model is downloaded.
nonisolated struct NeuralVoice: Equatable, Identifiable, Sendable {
    var id: String
    var name: String
    var language: String
    var gender: String?
}

/// Where a prompt's audio comes from.
nonisolated enum VoiceSource: Equatable, Sendable {
    case neural(String)
    case device(String)
    /// The server voice, nil for its default; the device voice still covers a miss.
    case cloud(String?)
}

/// Which voice speaks guidance: the user's pick, else the app's neural voice, else Apple's premium voice, else the
/// server's, with enhanced and then basic device voices covering a miss.
nonisolated enum VoiceSelection {
    private static func base(_ language: String) -> Substring {
        language.split(separator: "-").first ?? Substring(language)
    }

    private static func normalized(_ language: String) -> String {
        language.replacingOccurrences(of: "_", with: "-").lowercased()
    }

    /// The 1980s MacinTalk and 1990s Eloquence voices (Fred, Eddy…), listed as basic beside Samantha but robotic.
    private static let retroPrefixes = ["com.apple.speech.synthesis.voice.", "com.apple.eloquence."]

    static func isRetro(_ id: String) -> Bool { retroPrefixes.contains(where: id.hasPrefix) }

    private static func speaks(_ voiceLanguage: String, _ language: String) -> Bool {
        base(normalized(voiceLanguage)) == base(normalized(language))
    }

    /// Voices that speak `language`, retro ones left out, best first: quality, then the exact region, then the system
    /// default, then name.
    static func ranked(_ voices: [DeviceVoice], language: String) -> [DeviceVoice] {
        let wanted = normalized(language)
        return voices
            .filter { speaks($0.language, language) && !isRetro($0.id) }
            .sorted { a, b in
                if a.quality != b.quality { return a.quality > b.quality }
                let aExact = normalized(a.language) == wanted, bExact = normalized(b.language) == wanted
                if aExact != bExact { return aExact }
                if a.isSystemDefault != b.isSystemDefault { return a.isSystemDefault }
                return a.name.localizedStandardCompare(b.name) == .orderedAscending
            }
    }

    /// Neural voices for `language`, the exact region first, in catalogue order otherwise.
    static func ranked(_ voices: [NeuralVoice], language: String) -> [NeuralVoice] {
        let wanted = normalized(language)
        let matching = voices.filter { speaks($0.language, language) }
        return matching.filter { normalized($0.language) == wanted } + matching.filter { normalized($0.language) != wanted }
    }

    /// The device voice Automatic uses ahead of the server voice: only a premium one.
    static func automatic(_ voices: [DeviceVoice], language: String) -> DeviceVoice? {
        ranked(voices, language: language).first { $0.quality == .mostNatural }
    }

    /// What Automatic speaks with: a ready neural voice, else a premium device voice, else the server voice.
    static func automatic(_ voices: [DeviceVoice], neural: [NeuralVoice], language: String) -> VoiceSource {
        if let best = ranked(neural, language: language).first { return .neural(best.id) }
        if let best = automatic(voices, language: language) { return .device(best.id) }
        return .cloud(nil)
    }

    /// `neural` lists only the voices whose model is on the device; `deviceChoice` holds a neural or system voice id.
    static func source(_ voices: [DeviceVoice], neural: [NeuralVoice] = [], language: String, deviceChoice: String?,
                       cloudChoice: String?) -> VoiceSource {
        if let deviceChoice {
            if ranked(neural, language: language).contains(where: { $0.id == deviceChoice }) { return .neural(deviceChoice) }
            if ranked(voices, language: language).contains(where: { $0.id == deviceChoice }) { return .device(deviceChoice) }
        }
        if let cloudChoice { return .cloud(cloudChoice) }
        return automatic(voices, neural: neural, language: language)
    }

    /// The device voice that reads a prompt when the chosen source can't.
    static func fallback(_ voices: [DeviceVoice], language: String) -> DeviceVoice? {
        ranked(voices, language: language).first
    }

    /// The picker's sections, most natural first, empty ones left out.
    static func groups(_ voices: [DeviceVoice], language: String) -> [(quality: VoiceQuality, voices: [DeviceVoice])] {
        let ranked = ranked(voices, language: language)
        return VoiceQuality.allCases.reversed().compactMap { quality in
            let matching = ranked.filter { $0.quality == quality }
            return matching.isEmpty ? nil : (quality, matching)
        }
    }
}
