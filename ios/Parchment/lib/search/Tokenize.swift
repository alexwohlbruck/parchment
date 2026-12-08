import Foundation

/// Port of `web/src/lib/search/tokenize.ts`: lower-case words with accents stripped, for matching typed text.
nonisolated enum Tokenize {
    static func words(_ text: String) -> [String] {
        text.decomposedStringWithCanonicalMapping
            .unicodeScalars.filter { !$0.properties.isDiacritic }
            .reduce(into: "") { $0.unicodeScalars.append($1) }
            .lowercased()
            .split { !($0.isLetter || $0.isNumber) }
            .map(String.init)
    }

    static func everyTokenPrefixes(_ tokens: [String], _ words: [String]) -> Bool {
        tokens.allSatisfy { token in words.contains { $0.hasPrefix(token) } }
    }
}
