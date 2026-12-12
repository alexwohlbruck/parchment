import Foundation

public nonisolated enum SoundMode: String, CaseIterable, Equatable, Sendable {
    case all, alerts, silent

    /// The mode the sound button moves to next.
    public var next: SoundMode {
        let all = Self.allCases
        return all[(all.firstIndex(of: self)! + 1) % all.count]
    }
}

public nonisolated struct SpeechPreferences: Equatable, Sendable {
    public var rate = 1.0
    /// Voice id per locale; absent or empty picks automatically.
    public var voices: [String: String] = [:]

    public static let defaults = SpeechPreferences()

    public static func merge(_ stored: JSONValue?) -> SpeechPreferences {
        var prefs = SpeechPreferences()
        guard let root = stored?.objectValue else { return prefs }
        if let rate = root["rate"]?.numberValue { prefs.rate = rate }
        if let voices = root["voices"]?.objectValue { prefs.voices = voices.compactMapValues(\.stringValue) }
        return prefs
    }

    public var json: JSONValue {
        .object(["rate": .number(rate), "voices": .object(voices.mapValues { .string($0) })])
    }

    public func voice(for locale: String) -> String? {
        voices[locale]?.nilIfEmpty
    }
}
