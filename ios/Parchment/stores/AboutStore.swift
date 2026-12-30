import Foundation
import Observation

/// Whether the About sheet is showing; the map's attribution button and the account menu open it. Also the latest
/// release, for the account menu's What's new.
@Observable
final class AboutStore {
    static let shared = AboutStore()

    static let docsURL = URL(string: "https://docs.parchment.app")!
    static let apiDocsURL = URL(string: "https://docs.parchment.app/api")!

    var isOpen = false
    private(set) var latestRelease: GitHubReleasesService.Summary?
    @ObservationIgnored private var loadingRelease = false

    func loadLatestRelease() async {
        guard latestRelease == nil, !loadingRelease else { return }
        loadingRelease = true
        defer { loadingRelease = false }
        latestRelease = await GitHubReleasesService.fetchLatest()
    }
}
