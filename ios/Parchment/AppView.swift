import SwiftUI

struct AppView: View {
    @State private var sheetDetent = AppView.initialDetent
    @Environment(\.scenePhase) private var scenePhase
    @State private var wasInBackground = false

    private let auth = AuthStore.shared
    private let servers = ServerStore.shared
    private let router = Router.shared

    var body: some View {
        Group {
            if isGallery {
                galleryRoute
            } else if auth.isSignedIn {
                MapView(controlsVisible: controlsVisible)
                    .overlay { fullScreenRoute }
                    .sheet(isPresented: .constant(showsSheets)) {
                        MobileNavigation(detent: $sheetDetent)
                    }
                    .task { await auth.refresh() }
            } else {
                SignInView()
            }
        }
        .tint(Theme.primary)
        .onAppear {
            ThemeStore.shared.apply()
        }
        .onChange(of: scenePhase) { _, phase in
            // Stands in for live updates until the apps have Realtime.
            if phase == .background { wasInBackground = true }
            if phase == .active, wasInBackground {
                wasInBackground = false
                if auth.isSignedIn { Task { await auth.refresh() } }
            }
        }
        .onChange(of: servers.selected) { _, server in
            auth.restore(for: server)
            PlaceService.shared.clearCache()
        }
        .onChange(of: auth.isSignedIn) { _, signedIn in
            if !signedIn {
                PlaceService.shared.clearCache()
                router.home()
                Task { await LayersStore.shared.signOut(server: servers.selected) }
            }
        }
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

    @ViewBuilder
    private var fullScreenRoute: some View {
        switch container {
        case .immersive, .page: MapRouteView(route: router.route)
        case .dashboard, .contentSheet, .settingsDialog, .hiddenUI: EmptyView()
        }
    }

    private var isGallery: Bool {
        #if DEBUG
        LaunchOptions.route == "item-icons"
        #else
        false
        #endif
    }

    @ViewBuilder
    private var galleryRoute: some View {
        #if DEBUG
        ItemIconGallery()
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
