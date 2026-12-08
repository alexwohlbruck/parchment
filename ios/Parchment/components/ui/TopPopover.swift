import SwiftUI
import UIKit

/// A popover presented from whatever is frontmost, so a control floating over the map can show one without
/// SwiftUI dismissing the content sheet to make room for it. It stays a popover on iPhone.
@MainActor
enum TopPopover {
    static func present(_ content: some View, from rect: CGRect, size: CGSize) {
        guard let window = UIApplication.shared.connectedScenes.compactMap({ ($0 as? UIWindowScene)?.keyWindow }).first,
              var top = window.rootViewController else { return }
        while let next = top.presentedViewController, !next.isBeingDismissed { top = next }
        let host = UIHostingController(rootView: content)
        host.modalPresentationStyle = .popover
        host.preferredContentSize = size
        if let popover = host.popoverPresentationController {
            popover.sourceView = window
            popover.sourceRect = rect
            popover.permittedArrowDirections = [.down, .up]
            popover.delegate = Adaptation.shared
        }
        top.present(host, animated: true)
    }

    private final class Adaptation: NSObject, UIPopoverPresentationControllerDelegate {
        static let shared = Adaptation()

        func adaptivePresentationStyle(for controller: UIPresentationController, traitCollection: UITraitCollection) -> UIModalPresentationStyle {
            .none
        }
    }
}
