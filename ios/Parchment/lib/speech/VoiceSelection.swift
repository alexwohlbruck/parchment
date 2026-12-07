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
}

/// Where a prompt's audio comes from.
nonisolated enum VoiceSource: Equatable, Sendable {
    case device(String)
    /// The server voice, nil for its default; the device voice still covers a miss.
    case cloud(String?)
}

/// Which voice speaks guidance: the user's pick, else the best on-device voice, else the server's when the device has
/// only basic voices for the language.
nonisolated enum VoiceSelection {
    private static func base(_ language: String) -> Substring {
        language.split(separator: "-").first ?? Substring(language)
    }

    private static func normalized(_ language: String) -> String {
        language.replacingOccurrences(of: "_", with: "-").lowercased()
    }

    /// Voices that speak `language`, best first: quality, then the exact region, then name.
    static func ranked(_ voices: [DeviceVoice], language: String) -> [DeviceVoice] {
        let wanted = normalized(language)
        let wantedBase = base(wanted)
        return voices
            .filter { base(normalized($0.language)) == wantedBase }
            .sorted { a, b in
                if a.quality != b.quality { return a.quality > b.quality }
                let aExact = normalized(a.language) == wanted, bExact = normalized(b.language) == wanted
                if aExact != bExact { return aExact }
                return a.name.localizedStandardCompare(b.name) == .orderedAscending
            }
    }

    /// The device voice Automatic uses, nil when only basic ones are installed.
    static func automatic(_ voices: [DeviceVoice], language: String) -> DeviceVoice? {
        ranked(voices, language: language).first { $0.quality > .basic }
    }

    static func source(_ voices: [DeviceVoice], language: String, deviceChoice: String?, cloudChoice: String?) -> VoiceSource {
        if let deviceChoice, ranked(voices, language: language).contains(where: { $0.id == deviceChoice }) { return .device(deviceChoice) }
        if let cloudChoice { return .cloud(cloudChoice) }
        if let best = automatic(voices, language: language) { return .device(best.id) }
        return .cloud(nil)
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
