import Foundation
import ParchmentKit

/// Loads the bundled what3words data off the main thread on first use and keeps it for the session.
actor WhatFreeWordsService {
    static let shared = WhatFreeWordsService()

    struct MissingData: Error {}

    private var loading: Task<WhatFreeWords, Error>?

    func encoder() async throws -> WhatFreeWords {
        if let loading { return try await loading.value }
        let task = Task.detached(priority: .utility) { try Self.load() }
        loading = task
        do {
            return try await task.value
        } catch {
            loading = nil
            throw error
        }
    }

    /// `///filled.count.soap`, or nil when the point has no square or the data won't load.
    func address(at point: Coordinates) async -> String? {
        guard let words = try? await encoder().words(lat: point.lat, lng: point.lng) else { return nil }
        return "///\(words)"
    }

    private nonisolated static func load() throws -> WhatFreeWords {
        guard let wordsURL = Bundle.main.url(forResource: "whatfreewords-words", withExtension: "txt"),
              let regionsURL = Bundle.main.url(forResource: "whatfreewords-regions", withExtension: "bin")
        else { throw MissingData() }
        let words = try String(contentsOf: wordsURL, encoding: .utf8)
            .split(separator: "\n", omittingEmptySubsequences: false).map(String.init)
        let regions = WhatFreeWords.decodeRegions(Array(try Data(contentsOf: regionsURL)))
        return WhatFreeWords(words: words.last == "" ? Array(words.dropLast()) : words, regions: regions)
    }
}
