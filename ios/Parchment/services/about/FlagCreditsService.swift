import Foundation

/// The credits for the map's flag pictures (`flag-credits.service.ts`).
nonisolated enum FlagCreditsService {
    /// Empty offline and on a server without them.
    static func fetch(from server: URL) async -> [FlagCredit] {
        let url = server.appending(path: "proxy/barrelman/objects/flags/credits")
        guard let (data, response) = try? await URLSession.shared.data(from: url),
              (response as? HTTPURLResponse)?.statusCode == 200
        else { return [] }
        return FlagCredit.list(from: data)
    }
}
