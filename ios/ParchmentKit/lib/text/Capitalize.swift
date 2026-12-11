extension String {
    /// The first letter upper-cased, as the web's `capitalize`.
    public nonisolated var capitalizedFirst: String {
        prefix(1).uppercased() + dropFirst()
    }
}

extension String {
    /// Underscores and hyphens to spaces, then each word's first letter upper-cased, as the web's `formatWord`.
    public nonisolated var formattedWord: String {
        var result = ""
        var atWordStart = true
        for character in self {
            let next: Character = character == "_" || character == "-" ? " " : character
            let isWordCharacter = next.isASCII && (next.isLetter || next.isNumber || next == "_")
            result.append(atWordStart && isWordCharacter ? Character(next.uppercased()) : next)
            atWordStart = next == " "
        }
        return result
    }
}

extension String {
    public nonisolated var nilIfEmpty: String? { isEmpty ? nil : self }
    public nonisolated var trimmed: String { trimmingCharacters(in: .whitespacesAndNewlines) }
}
