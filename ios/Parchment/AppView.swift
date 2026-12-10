import SwiftUI

struct AppView: View {
    @State private var sheetDetent = AppView.initialDetent
    @Environment(\.scenePhase) private var scenePhase

    private let auth = AuthStore.shared
    private let servers = ServerStore.shared
    private let router = Router.shared
    private let bootstrap = AuthBootstrap.shared

    var body: some View {
        Group {
            if isGallery {
                galleryRoute
            } else if auth.isSignedIn {
                StreetViewLayout { MapView(controlsVisible: controlsVisible) }
                    .overlay { fullScreenRoute }
                    .overlay(alignment: .top) { RestoreNoticeBanner() }
                    .overlay(alignment: .top) {
                        if ![.immersive, .hiddenUI].contains(router.route.container) { GuidanceReturnBar() }
                    }
                    .sheet(isPresented: .constant(showsSheets)) {
                        MobileNavigation(detent: $sheetDetent)
                    }
            } else if router.route.isPublicLink {
                PublicLinkShell()
            } else {
                SignInView()
            }
        }
        .tint(Theme.primary)
        .onAppear {
            ThemeStore.shared.apply()
            CanvasMapAppearance.restore()
            BannerWindow.install()
        }
        .task(id: AccountKey(server: auth.server, signedIn: auth.isSignedIn, userId: auth.me?.id)) {
            await bootstrap.accountChanged()
        }
        .onChange(of: scenePhase) { _, phase in
            bootstrap.scenePhaseChanged(to: phase)
            GuidanceStore.shared.setForeground(phase == .active)
            AlternativeRoutesStore.shared.setForeground(phase == .active)
            BetterItineraryStore.shared.setForeground(phase == .active)
        }
        .onChange(of: servers.selected) { _, server in bootstrap.serverChanged(to: server) }
        .onChange(of: ConnectivityStore.shared.status) { _, status in
            AccessibilityAnnouncer.announce(SyncStore.shared.chipLabel(status: status))
        }
        .onChange(of: auth.isSignedIn) { _, signedIn in
            if !signedIn { router.home() }
        }
    }

    private struct AccountKey: Equatable {
        var server: URL
        var signedIn: Bool
        var userId: String?
    }

    private var container: RouteContainer { router.route.container }

    private var showsSheets: Bool {
        switch container {
        case .dashboard, .contentSheet, .settingsDialog: true
        case .immersive, .hiddenUI, .page: false
        }
    }

    private var controlsVisible: Bool {
        switch container {
        case .dashboard, .contentSheet: sheetDetent == .peek
        case .settingsDialog, .immersive, .hiddenUI, .page: false
        }
    }

    /// Street view hides guidance or the route preview under it rather than closing it, so Close returns to it as it was.
    @ViewBuilder
    private var fullScreenRoute: some View {
        if let route = fullScreenRouteValue {
            MapRouteView(route: route)
                .opacity(container == .hiddenUI ? 0 : 1)
                .allowsHitTesting(container != .hiddenUI)
        }
    }

    private var fullScreenRouteValue: AppRoute? {
        switch container {
        case .immersive, .page: router.route
        case .hiddenUI: router.immersive
        case .dashboard, .contentSheet, .settingsDialog: nil
        }
    }

    private var isGallery: Bool {
        #if DEBUG
        ["item-icons", "transit-bullets"].contains(LaunchOptions.route)
        #else
        false
        #endif
    }

    @ViewBuilder
    private var galleryRoute: some View {
        #if DEBUG
        if LaunchOptions.route == "transit-bullets" { RouteBulletGallery() } else { ItemIconGallery() }
        #endif
    }

    private static var initialDetent: PresentationDetent {
        #if DEBUG
        switch LaunchOptions.sheet {
        case "half": return .half
        case "full": return .large
        default: break
        }
        #endif
        // A launch that opens a routed view keeps the sheet down, as the web's `startIndex`.
        return AppStore.shared.homeSheetStart == .library && Router.shared.route == .map ? .half : .peek
    }
}
