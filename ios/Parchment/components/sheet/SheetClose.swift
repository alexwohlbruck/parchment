import SwiftUI
import ParchmentKit

/// The sheet's Close, the last of a page's bar items, which always returns to the map. On iPhone Duo's cover screen
/// the system moves it into the bar beside the status region with the page's other items.
struct SheetCloseItem: ToolbarContent {
    @Environment(Router.self) private var router
    /// Added by the container rather than the page, it takes the placement that follows the page's own items.
    var placement: ToolbarItemPlacement = .topBarTrailing

    /// The Mac's card draws its own Close in its header (`PaneBar`).
    var body: some ToolbarContent {
        if !AppPlatform.isMac {
            ToolbarItem(placement: placement) {
                Button(role: .close) { router.home() }
            }
        }
    }
}

/// A page that puts Close after its own bar items, so the container doesn't add a second one ahead of them.
struct SheetCloseDeclaredKey: PreferenceKey {
    static let defaultValue = false
    static func reduce(value: inout Bool, nextValue: () -> Bool) { value = value || nextValue() }
}

extension View {
    /// Close is already among this page's bar items.
    func declaresSheetClose(_ declared: Bool = true) -> some View { preference(key: SheetCloseDeclaredKey.self, value: declared) }

    /// Close as the page's last bar item, unless the page put one after its own items.
    func sheetCloseToolbar() -> some View { modifier(SheetCloseToolbar()) }
}

private struct SheetCloseToolbar: ViewModifier {
    @State private var declared = false

    func body(content: Content) -> some View {
        content
            .onPreferenceChange(SheetCloseDeclaredKey.self) { declared = $0 }
            .toolbar { if !declared { SheetCloseItem(placement: .primaryAction) } }
    }
}

/// Close in a card that draws its own header instead of a bar, as Maps' place card does.
struct CardCloseButton: View {
    static let size: CGFloat = 44
    let action: () -> Void

    var body: some View {
        Button(role: .close, action: action) {
            Image(systemName: "xmark").scaledFont(17, weight: .medium, relativeTo: .body, cap: .xxxLarge)
        }
        .buttonStyle(.glass)
        .buttonBorderShape(.circle)
        .controlSize(.large)
        .frame(width: Self.size, height: Self.size)
    }
}
