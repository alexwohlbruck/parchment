import Foundation

/// The latest stable release on GitHub, for the account menu's What's new (`github-releases.service.ts`).
nonisolated enum GitHubReleasesService {
    static let releasesURL = URL(string: "https://github.com/alexwohlbruck/parchment/releases")!
    private static let latestURL = URL(string: "https://api.github.com/repos/alexwohlbruck/parchment/releases/latest")!

    struct Summary: Equatable, Sendable {
        var title: String
        var url: URL
    }

    /// The release's name, else its tag.
    static func summary(from data: Data) -> Summary? {
        struct Release: Decodable {
            let tag_name: String
            let name: String?
            let html_url: String
        }
        guard let release = try? JSONDecoder().decode(Release.self, from: data), let url = URL(string: release.html_url)
        else { return nil }
        return Summary(title: release.name.flatMap { $0.isEmpty ? nil : $0 } ?? release.tag_name, url: url)
    }

    /// Nil on any failure.
    static func fetchLatest() async -> Summary? {
        var request = URLRequest(url: latestURL)
        request.setValue("application/vnd.github.v3+json", forHTTPHeaderField: "Accept")
        guard let (data, response) = try? await URLSession.shared.data(for: request),
              (response as? HTTPURLResponse)?.statusCode == 200
        else { return nil }
        return summary(from: data)
    }
}
