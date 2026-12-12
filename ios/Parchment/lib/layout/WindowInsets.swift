import UIKit

extension UIApplication {
    /// The key window's bottom safe area, which a height detent's sheet reaches down over.
    var windowBottomInset: CGFloat {
        connectedScenes.compactMap { ($0 as? UIWindowScene)?.keyWindow }.first?.safeAreaInsets.bottom ?? 0
    }
}
