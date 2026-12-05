import SwiftUI

extension PresentationDetent {
    static let peek = Self.height(MobileNavigation.peekHeight)
}

/// The persistent sheet over the map, hosting the dashboard.
struct MobileNavigation: View {
    static let peekHeight: CGFloat = 65

    @Binding var detent: PresentationDetent

    private let router = Router.shared

    var body: some View {
        DashboardHome(
            isCollapsed: detent == .peek,
            onSearchFocus: { detent = .large }
        )
        .presentationDetents([.peek, .medium, .large], selection: $detent)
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
