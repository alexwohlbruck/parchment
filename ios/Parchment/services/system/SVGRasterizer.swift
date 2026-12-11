import UIKit
import WebKit

/// Draws an SVG into a bitmap with WebKit, the only SVG renderer iOS offers for arbitrary files. Brand logos
/// arrive as SVG.
@MainActor
final class SVGRasterizer: NSObject, WKNavigationDelegate {
    private var webView: WKWebView?
    private var loaded: CheckedContinuation<Void, Error>?

    static func image(_ svg: Data, size: CGSize) async throws -> UIImage {
        try await SVGRasterizer().render(svg, size: size)
    }

    private func render(_ svg: Data, size: CGSize) async throws -> UIImage {
        let configuration = WKWebViewConfiguration()
        configuration.websiteDataStore = .nonPersistent()
        let webView = WKWebView(frame: CGRect(origin: .zero, size: size), configuration: configuration)
        webView.isOpaque = false
        webView.backgroundColor = .clear
        webView.scrollView.backgroundColor = .clear
        webView.navigationDelegate = self
        self.webView = webView
        let html = """
        <html><head><meta name="viewport" content="width=\(Int(size.width)),initial-scale=1"></head>
        <body style="margin:0;background:transparent"><img src="data:image/svg+xml;base64,\(svg.base64EncodedString())"
        style="width:100vw;height:100vh;object-fit:contain"></body></html>
        """
        try await withCheckedThrowingContinuation { continuation in
            loaded = continuation
            webView.loadHTMLString(html, baseURL: nil)
        }
        let snapshot = WKSnapshotConfiguration()
        snapshot.rect = CGRect(origin: .zero, size: size)
        snapshot.afterScreenUpdates = true
        return try await webView.takeSnapshot(configuration: snapshot)
    }

    func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
        loaded?.resume()
        loaded = nil
    }

    func webView(_ webView: WKWebView, didFail navigation: WKNavigation!, withError error: Error) {
        loaded?.resume(throwing: error)
        loaded = nil
    }
}
