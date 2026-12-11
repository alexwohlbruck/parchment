import Foundation

/// `voice-filters.ts`: narrowing the voice list by region and gender. Nil filters let everything through.
nonisolated enum VoiceFilters {
    static func baseLanguage(_ tag: String) -> String {
        String(tag.split(separator: "-").first ?? Substring(tag)).lowercased()
    }

    /// The region subtag, e.g. `GB` from `en-GB`.
    static func region(_ language: String) -> String? {
        let parts = language.split(separator: "-")
        return parts.count > 1 ? parts[1].uppercased() : nil
    }

    /// The regions the language's voices cover, in first-seen order.
    static func regions(_ languages: [String], language: String) -> [String] {
        var seen: [String] = []
        for tag in languages where baseLanguage(tag) == language {
            if let region = region(tag), !seen.contains(region) { seen.append(region) }
        }
        return seen
    }

    static func genders(_ genders: [String?]) -> [String] {
        Array(Set(genders.compactMap(\.self))).sorted()
    }

    static func matches(language tag: String, gender: String?, region: String?, wantedGender: String?) -> Bool {
        (region == nil || self.region(tag) == region) && (wantedGender == nil || gender == wantedGender)
    }
}
