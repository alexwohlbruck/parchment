import Foundation

/// The detail source's tile URL with or without the deck pieces, as the web's `withDeckPieces` builds it.
nonisolated enum DeckTiles {
    static func url(_ url: String, param: String, on: Bool) -> String {
        let parts = url.split(separator: "?", maxSplits: 1, omittingEmptySubsequences: false)
        let path = String(parts[0])
        var query = parts.count > 1 ? parts[1].split(separator: "&").map(String.init) : []
        query.removeAll { $0 == param }
        if on { query.append(param) }
        return query.isEmpty ? path : "\(path)?\(query.joined(separator: "&"))"
    }

    /// The style JSON with `source`'s tile URLs rewritten, leaving the rest of the text untouched.
    static func style(_ json: String, source: String, param: String, on: Bool) -> String {
        struct Style: Decodable {
            struct Source: Decodable { var tiles: [String]? }
            var sources: [String: Source]
        }
        guard let style = try? JSONDecoder().decode(Style.self, from: Data(json.utf8)),
              let tiles = style.sources[source]?.tiles
        else { return json }
        var rewritten = json
        for tile in Set(tiles) {
            let replacement = url(tile, param: param, on: on)
            guard replacement != tile, let from = quoted(tile), let to = quoted(replacement) else { continue }
            rewritten = rewritten.replacingOccurrences(of: from, with: to)
        }
        return rewritten
    }

    private static func quoted(_ string: String) -> String? {
        let encoder = JSONEncoder()
        encoder.outputFormatting = .withoutEscapingSlashes
        return (try? encoder.encode(string)).flatMap { String(data: $0, encoding: .utf8) }
    }
}
