import Foundation

/// The web's `fuzzyFilter` over `fuzzysort`: every typed character must appear in order in one of the keys, and
/// matches that start a word or run together rank first.
nonisolated enum FuzzyFilter {
    /// The items matching `term`, best first, ties in their original order. An empty term keeps every item.
    static func filter<T>(_ items: [T], term: String, keys: (T) -> [String?]) -> [T] {
        let needle = fold(term).filter { !$0.isWhitespace }
        guard !needle.isEmpty else { return items }
        let scored = items.enumerated().compactMap { index, item -> (score: Int, index: Int, item: T)? in
            let best = keys(item).compactMap { $0.flatMap { score(needle, in: fold($0)) } }.max()
            return best.map { ($0, index, item) }
        }
        return scored.sorted { $0.score != $1.score ? $0.score > $1.score : $0.index < $1.index }.map(\.item)
    }

    /// Higher is better; nil when the characters don't all appear in order.
    static func score(_ needle: String, in haystack: String) -> Int? {
        let hay = Array(haystack), chars = Array(needle)
        guard !chars.isEmpty, chars.count <= hay.count else { return chars.isEmpty ? 0 : nil }
        if let range = haystack.range(of: needle) {
            let start = haystack.distance(from: haystack.startIndex, to: range.lowerBound)
            let atWord = start == 0 || !hay[start - 1].isLetterOrNumber
            return 1000 - start + (start == 0 ? 400 : atWord ? 200 : 0) - (hay.count - chars.count)
        }
        var score = 0, next = 0, run = 0
        for (index, character) in hay.enumerated() where next < chars.count && character == chars[next] {
            let atWord = index == 0 || !hay[index - 1].isLetterOrNumber
            run = (next > 0 && index > 0 && hay[index - 1] == chars[next - 1]) ? run + 1 : 0
            score += 10 + (atWord ? 20 : 0) + run * 5
            next += 1
        }
        return next == chars.count ? score - (hay.count - chars.count) : nil
    }

    static func fold(_ text: String) -> String {
        text.folding(options: [.caseInsensitive, .diacriticInsensitive], locale: nil).lowercased()
    }
}

private nonisolated extension Character {
    var isLetterOrNumber: Bool { isLetter || isNumber }
}
