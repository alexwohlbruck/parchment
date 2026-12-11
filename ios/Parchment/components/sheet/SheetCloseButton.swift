import SwiftUI
import ParchmentKit

/// The content sheet's one Close, which always returns to the map. It sits over the sheet rather than in each page's
/// bar, so a push or pop (including the zoom back into a row) never fades and re-lays it. Back comes from the stack.
struct SheetCloseButton: View {
    @Environment(Router.self) private var router
    static let size: CGFloat = 44

    var body: some View {
        Button(role: .close) { router.home() } label: {
            Image(systemName: "xmark").scaledFont(17, weight: .medium, relativeTo: .body, cap: .xxxLarge)
        }
        .buttonStyle(.glass)
        .buttonBorderShape(.circle)
        .controlSize(.large)
        .frame(width: Self.size, height: Self.size)
        .padding(.top, 15)
        .padding(.trailing, 16)
    }
}

/// Room at the end of a page's trailing bar items for the sheet's Close, which floats over that spot.
struct SheetCloseRoom: ToolbarContent {
    /// The Mac's sidebar puts a real Close in the bar instead.
    var body: some ToolbarContent {
        if !AppPlatform.isMac {
            ToolbarItem(placement: .topBarTrailing) {
                Color.clear.frame(width: SheetCloseButton.size - 8, height: SheetCloseButton.size).accessibilityHidden(true)
            }
            .sharedBackgroundVisibility(.hidden)
        }
    }
}
