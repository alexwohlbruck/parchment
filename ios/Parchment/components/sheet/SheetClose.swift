import SwiftUI
import ParchmentKit

/// The sheet's Close, which always returns to the map: trailing on a horizontal bar, first on iPhone Duo's vertical one.
struct SheetCloseItem: ToolbarContent {
    @Environment(Router.self) private var router

    /// The Mac's card draws its own Close in its header (`PaneBar`).
    var body: some ToolbarContent {
        if !AppPlatform.isMac {
            CloseItem { router.home() }
        }
    }
}

/// A page that declares Close among its own bar items, so the container doesn't add a second one.
struct SheetCloseDeclaredKey: PreferenceKey {
    static let defaultValue = false
    static func reduce(value: inout Bool, nextValue: () -> Bool) { value = value || nextValue() }
}

extension View {
    /// Close is already among this page's bar items.
    func declaresSheetClose(_ declared: Bool = true) -> some View { preference(key: SheetCloseDeclaredKey.self, value: declared) }

    /// The sheet's Close, unless the page declared its own.
    func sheetCloseToolbar() -> some View { modifier(SheetCloseToolbar()) }
}

private struct SheetCloseToolbar: ViewModifier {
    @State private var declared = false

    func body(content: Content) -> some View {
        content
            .onPreferenceChange(SheetCloseDeclaredKey.self) { declared = $0 }
            .toolbar { if !declared { SheetCloseItem() } }
    }
}
