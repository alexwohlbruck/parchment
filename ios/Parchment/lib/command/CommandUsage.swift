import Foundation

/// The web's `command-usage.ts`: the palette's Frequent group, from the last 20 commands run.
nonisolated enum CommandUsage {
    struct Use: Codable, Equatable, Sendable {
        let id: String
        let at: Date
    }

    static let limit = 20
    static let suggestedLimit = 5

    static func record(_ uses: [Use], id: String, now: Date) -> [Use] {
        Array((uses + [Use(id: id, at: now)]).suffix(limit))
    }

    /// Each use counts 1 on the day it happened, ½ a day later, ⅓ after two, and so on.
    static func weights(_ uses: [Use], now: Date) -> [String: Double] {
        uses.reduce(into: [:]) { weights, use in
            let ageDays = max(0, now.timeIntervalSince(use.at)) / 86_400
            weights[use.id, default: 0] += 1 / (1 + ageDays)
        }
    }

    static func suggest<T>(_ commands: [T], id: (T) -> String, uses: [Use], now: Date, limit: Int = suggestedLimit) -> [T] {
        let weights = weights(uses, now: now)
        return commands.filter { weights[id($0)] != nil }
            .enumerated()
            .sorted { weights[id($0.element)]! != weights[id($1.element)]! ? weights[id($0.element)]! > weights[id($1.element)]! : $0.offset < $1.offset }
            .prefix(limit)
            .map(\.element)
    }
}
