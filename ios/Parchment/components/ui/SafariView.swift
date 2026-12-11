import SafariServices
import SwiftUI

/// The in-app browser.
struct SafariView: UIViewControllerRepresentable {
    let url: URL

    func makeUIViewController(context: Context) -> SFSafariViewController {
        let controller = SFSafariViewController(url: url)
        controller.preferredControlTintColor = Theme.primaryUIColor
        return controller
    }

    func updateUIViewController(_ controller: SFSafariViewController, context: Context) {}
}

/// A URL to show in the in-app browser.
struct BrowserPage: Identifiable {
    let url: URL
    var id: URL { url }
}
