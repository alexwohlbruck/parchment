import Foundation
@testable import Parchment
import Testing

struct AccountMenuTests {
    @Test func whatsNewNamesTheReleaseElseItsTag() {
        let named = Data(#"{"tag_name":"v0.29.0","name":"Offline ready","html_url":"https://github.com/a/b/releases/tag/v0.29.0"}"#.utf8)
        #expect(GitHubReleasesService.summary(from: named)
            == .init(title: "Offline ready", url: URL(string: "https://github.com/a/b/releases/tag/v0.29.0")!))
        let unnamed = Data(#"{"tag_name":"v0.29.0","name":"","html_url":"https://github.com/a/b"}"#.utf8)
        #expect(GitHubReleasesService.summary(from: unnamed)?.title == "v0.29.0")
        #expect(GitHubReleasesService.summary(from: Data("{}".utf8)) == nil)
    }

    @Test @MainActor func shortcutsFilterByTheirLabel() {
        let all = Hotkey.items(in: .map)
        #expect(HotkeysSheet.filter(all, query: " ") == all)
        #expect(HotkeysSheet.filter(all, query: "zoom") == [.zoomIn, .zoomOut])
    }
}
