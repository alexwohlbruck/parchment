import SwiftUI

extension PresentationDetent {
    static let peek = Self.height(MobileNavigation.peekHeight)
}

/// The persistent sheet over the map, hosting the dashboard.
struct MobileNavigation: View {
    static let inset: CGFloat = 12
    static let searchHeight: CGFloat = 48
    static let peekHeight = searchHeight + inset * 2
    // iOS 26 lays a short sheet's content out this far below its visible centre.
    static let peekContentDrop: CGFloat = 3

    @Binding var detent: PresentationDetent

    private let router = Router.shared

    var body: some View {
        DashboardHome(
            isCollapsed: detent == .peek,
            onSearchFocus: { detent = .large }
        )
        .presentationDetents([.peek, .medium, .large], selection: $detent)
        .presentationDragIndicator(.hidden)
        .presentationBackgroundInteraction(.enabled(upThrough: .medium))
        .interactiveDismissDisabled()
        .sheet(isPresented: settingsPresented) {
            SettingsView()
        }
    }

    private var settingsPresented: Binding<Bool> {
        Binding(
            get: { router.route == .settings },
            set: { if !$0 { router.dismiss() } }
        )
    }
}
