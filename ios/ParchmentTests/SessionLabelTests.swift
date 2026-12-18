@testable import Parchment
@testable import ParchmentKit
import Testing

/// Expected labels come from the web's `ua-parser-js` over the same user agents.
struct SessionLabelTests {
    @Test(arguments: [
        ("Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36", "Mac OS · Chrome"),
        ("Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.1 Safari/605.1.15", "Mac OS · Safari"),
        ("Mozilla/5.0 (Macintosh; Intel Mac OS X 10.15; rv:133.0) Gecko/20100101 Firefox/133.0", "Mac OS · Firefox"),
        ("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36 Edg/131.0.0.0", "Windows · Edge"),
        ("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36", "Windows · Chrome"),
        ("Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:133.0) Gecko/20100101 Firefox/133.0", "Windows · Firefox"),
        ("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36 OPR/115.0.0.0", "Windows · Opera"),
        ("Mozilla/5.0 (iPhone; CPU iPhone OS 18_1 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.1 Mobile/15E148 Safari/604.1", "iOS · Mobile Safari"),
        ("Mozilla/5.0 (iPhone; CPU iPhone OS 18_1 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) CriOS/131.0.6778.73 Mobile/15E148 Safari/604.1", "iOS · Chrome"),
        ("Mozilla/5.0 (iPad; CPU OS 18_1 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.1 Mobile/15E148 Safari/604.1", "iOS · Mobile Safari"),
        ("Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36", "Android · Chrome"),
        ("Mozilla/5.0 (Linux; Android 14; SM-S918B) AppleWebKit/537.36 (KHTML, like Gecko) SamsungBrowser/26.0 Chrome/122.0.0.0 Mobile Safari/537.36", "Android · Samsung Internet"),
        ("Mozilla/5.0 (Android 14; Mobile; rv:133.0) Gecko/133.0 Firefox/133.0", "Android · Firefox"),
        ("Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36", "Linux · Chrome"),
        ("Mozilla/5.0 (X11; Ubuntu; Linux x86_64; rv:133.0) Gecko/20100101 Firefox/133.0", "Ubuntu · Firefox"),
        ("Mozilla/5.0 (X11; CrOS x86_64 14541.0.0) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36", "Chromium OS · Chrome"),
        ("Parchment/0.1.0 (iOS 26.0; iPhone17,1)", "iOS · Parchment"),
        ("Parchment/0.1.0 (Android 16; Pixel 9)", "Android · Parchment"),
    ])
    func labelsAsTheWebDoes(userAgent: String, label: String) {
        #expect(SessionLabel.label(userAgent) == label)
    }

    @Test(arguments: ["curl/8.7.1", "Bun/1.2.0", "node", ""])
    func unknownAgentsHaveNoLabel(userAgent: String) {
        #expect(SessionLabel.label(userAgent) == nil)
    }

    @Test func missingPartsAreLeftForTheFallbacks() {
        #expect(SessionLabel.parse("Mozilla/5.0 (Android 14; Mobile)") == SessionLabel.Parts(os: "Android", client: nil))
        #expect(SessionLabel.parse(nil) == SessionLabel.Parts())
    }

    @Test func anotherAppsParchmentTokenIsntOurs() {
        #expect(SessionLabel.parse("Parchment/1.0 (Windows NT 10.0)").client != "Parchment")
    }

    @Test func theAppsOwnAgentReadsAsParchment() {
        #expect(SessionLabel.label(AppInfo.userAgent) == "iOS · Parchment")
    }

    @Test func symbolsFollowTheDevice() {
        #expect(SessionLabel.symbol(platform: "watchos", userAgent: nil) == "applewatch")
        #expect(SessionLabel.symbol(platform: nil, userAgent: "Parchment/0.1.0 (iOS 26.0; iPhone17,1)") == "iphone")
        #expect(SessionLabel.symbol(platform: nil, userAgent: "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) Version/18.1 Safari/605.1.15") == "laptopcomputer")
        #expect(SessionLabel.symbol(platform: nil, userAgent: "Mozilla/5.0 (Windows NT 10.0; Win64; x64) Chrome/131.0.0.0") == "desktopcomputer")
        #expect(SessionLabel.symbol(platform: nil, userAgent: nil) == "globe")
    }
}
