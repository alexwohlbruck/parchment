import LinkPresentation
import SwiftUI

/// The system share sheet for a link made on tap, when `ShareLink` can't wait for it. The title becomes the share's
/// subject and preview.
struct ActivityView: UIViewControllerRepresentable {
    let url: URL
    var title: String?

    func makeUIViewController(context: Context) -> UIActivityViewController {
        UIActivityViewController(activityItems: [LinkItem(url: url, title: title)], applicationActivities: nil)
    }

    func updateUIViewController(_ controller: UIActivityViewController, context: Context) {}

    private final class LinkItem: NSObject, UIActivityItemSource {
        let url: URL
        let title: String?

        init(url: URL, title: String?) {
            self.url = url
            self.title = title
        }

        func activityViewControllerPlaceholderItem(_ controller: UIActivityViewController) -> Any { url }

        func activityViewController(_ controller: UIActivityViewController, itemForActivityType type: UIActivity.ActivityType?) -> Any? { url }

        func activityViewController(_ controller: UIActivityViewController, subjectForActivityType type: UIActivity.ActivityType?) -> String {
            title ?? ""
        }

        func activityViewControllerLinkMetadata(_ controller: UIActivityViewController) -> LPLinkMetadata? {
            let metadata = LPLinkMetadata()
            metadata.originalURL = url
            metadata.url = url
            metadata.title = title
            return metadata
        }
    }
}
