import UIKit

extension UIApplication {
    /// The key window's bottom safe area, which a height detent's sheet reaches down over.
    var windowBottomInset: CGFloat {
        connectedScenes.compactMap { ($0 as? UIWindowScene)?.keyWindow }.first?.safeAreaInsets.bottom ?? 0
    }
}

/// A safe area's leading and trailing sides.
nonisolated struct HorizontalInsets: Equatable, Sendable {
    var leading: CGFloat = 0
    var trailing: CGFloat = 0
}
