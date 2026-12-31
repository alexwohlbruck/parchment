import Foundation

/// Whom to credit for one of the map's flag pictures (`lib/about/flag-credits.ts`).
nonisolated struct FlagCredit: Decodable, Hashable, Identifiable, Sendable {
    let key: String
    let title: String
    let author: String
    let license: String
    let licenseUrl: URL
    /// The page of the original picture.
    let source: URL
    var id: String { key }

    private var isComplete: Bool {
        [key, title, author, license].allSatisfy { !$0.trimmingCharacters(in: .whitespaces).isEmpty }
            && licenseUrl.scheme == "https" && source.scheme == "https"
    }

    /// The complete credits in an answer; none for anything else.
    static func list(from data: Data) -> [FlagCredit] {
        struct Row: Decodable {
            let credit: FlagCredit?
            init(from decoder: any Decoder) throws { credit = try? FlagCredit(from: decoder) }
        }
        struct Answer: Decodable { let credits: [Row] }
        let rows = (try? JSONDecoder().decode(Answer.self, from: data))?.credits ?? []
        return rows.compactMap(\.credit).filter(\.isComplete)
    }
}
