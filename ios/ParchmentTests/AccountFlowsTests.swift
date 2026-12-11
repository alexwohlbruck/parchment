import Foundation
import Testing
@testable import Parchment

/// 28b–28d: `ScopePicker.vue`, `oauth.service.ts`, `ViewUnavailable.vue`, `FeedbackDialog.test.ts` and `FeedbackScreenshots.vue`.
struct AccountFlowsTests {
    @Test func consentSendsTheChosenScopesInTheRequestsOrder() {
        let requested = ["places:read", "library:read", "library:write"]
        let off = OAuthService.toggle("library:read", on: false, selected: requested, requested: requested)
        #expect(off == ["places:read", "library:write"])
        #expect(OAuthService.toggle("library:read", on: true, selected: off, requested: requested) == requested)
        let body = OAuthService.approval(["client_id": "app", "scope": "places:read library:read", "state": "s"], scopes: ["places:read"])
        #expect(body == ["client_id": "app", "scope": "places:read", "state": "s"])
    }

    @Test func viewUnavailableOpensOnlyPathsInTheApp() {
        #expect(ViewUnavailableTarget.path(from: .offline(from: "/library")) == "/library")
        #expect(ViewUnavailableTarget.path(from: .offline(from: "https://evil.example")) == "/")
        #expect(ViewUnavailableTarget.path(from: .offline(from: "//evil.example")) == "/")
        #expect(ViewUnavailableTarget.path(from: .offline(from: nil)) == "/")
    }

    @Test func feedbackNeedsABoardAndASummary() {
        #expect(!FeedbackScreenshot.canSubmit(boardId: nil, title: "Broken"))
        #expect(!FeedbackScreenshot.canSubmit(boardId: "bugs", title: "   "))
        #expect(FeedbackScreenshot.canSubmit(boardId: "bugs", title: "Broken"))
    }

    @Test func screenshotsAreCheckedAndCapped() {
        let png = FeedbackScreenshot(data: Data([1]), mimeType: "image/png")
        let gif = FeedbackScreenshot(data: Data([1]), mimeType: "image/gif")
        let huge = FeedbackScreenshot(data: Data(count: FeedbackScreenshot.maxBytes + 1), mimeType: "image/jpeg")
        let first = FeedbackScreenshot.add([png, gif, huge], to: [])
        #expect(first.all == [png])
        #expect(first.problems == [.type, .tooLarge])
        let three = (0..<3).map { _ in FeedbackScreenshot(data: Data([2]), mimeType: "image/webp") }
        let capped = FeedbackScreenshot.add(three, to: first.all + [png])
        #expect(capped.all.count == FeedbackScreenshot.limit)
        #expect(capped.problems == [.limit])
    }
}
