import SwiftUI

struct AppView: View {
    @State private var sheetDetent = AppView.initialDetent
    @State private var cardDetent = FloatingSheetMetrics.Detent.peek
    @State private var cardHeight: CGFloat = 0
    @State private var window = CGSize.zero
    @State private var safeArea = EdgeInsets()
    @Environment(\.scenePhase) private var scenePhase
    @Environment(\.horizontalSizeClass) private var sizeClass

    private let auth = AuthStore.shared
    private let servers = ServerStore.shared
    private let router = Router.shared
    private let bootstrap = AuthBootstrap.shared
    private let commands = CommandStore.shared

    var body: some View {
        Group {
            if isGallery {
                galleryRoute
            } else if auth.isSignedIn {
                StreetViewLayout { MapView(controlsVisible: controlsVisible) }
                    .overlay(alignment: .bottomLeading) { card }
                    .overlay { fullScreenRoute }
                    .overlay(alignment: .top) { RestoreNoticeBanner() }
                    .overlay(alignment: .top) {
                        if ![.immersive, .hiddenUI].contains(router.route.container) { GuidanceReturnBar() }
                    }
                    .background { SlashShortcut() }
                    .onChange(of: commands.isPaletteOpen || commands.confirmingSignOut) { _, visible in
                        CommandPaletteWindow.update(visible: visible)
                    }
                    .sheet(isPresented: .constant(showsSheets && layout == .phone)) {
                        MobileNavigation(detent: $sheetDetent)
                    }
                    .onGeometryChange(for: CGSize.self) { $0.size } action: { window = $0 }
                    .onGeometryChange(for: EdgeInsets.self) { $0.safeAreaInsets } action: { safeArea = $0 }
                    .onChange(of: layout, initial: true) { old, new in switchLayout(from: old, to: new) }
                    .onChange(of: cardPadding, initial: true) { _, padding in
                        MapStore.shared.leadingCover = padding.leading
                        MapStore.shared.floatingBottomCover = padding.bottom
                    }
                    .onChange(of: cardTrailing, initial: true) { _, trailing in MapStore.shared.floatingCardTrailing = trailing }
                    .onChange(of: commands.cardToggleRequest) { toggleCard() }
                    .onChange(of: isCardRaised, initial: true) { _, raised in commands.isCardRaised = raised }
            } else if router.route.isPublicLink {
                PublicLinkShell()
            } else {
                SignInView()
            }
        }
        .tint(Theme.primary)
        .environment(\.layoutMode, layout)
        .onAppear {
            #if DEBUG
            launchPalette()
            #endif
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

    private var layout: LayoutMode { LayoutMode(regularWidth: sizeClass == .regular) }

    /// The wide layout's floating card at the bottom-leading corner; hidden with the sheets on immersive routes.
    @ViewBuilder
    private var card: some View {
        if layout == .wide, showsSheets {
            let margin = FloatingSheetMetrics.margin
            FloatingSheet(detent: $cardDetent, width: FloatingSheetMetrics.width(window: window.width),
                          available: max(0, window.height - margin * 2), onHeight: { cardHeight = $0 })
                .padding(margin)
                // On the card rather than the root, whose phone sheet would block a second presentation there.
                .sheet(isPresented: wideSettingsPresented) {
                    SettingsView()
                        .presentationSizing(.page)
                        .accessibilityAction(.escape) { router.home() }
                        .syncQueueSheet()
                }
                .droppedPinCard(when: !router.isSettingsOpen && MapToolsStore.shared.activeTool == .none)
                .mapToolSheet(when: !router.isSettingsOpen)
                .syncQueueSheet(when: !router.isSettingsOpen)
        }
    }

    private var cardPadding: FloatingSheetMetrics.MapPadding {
        guard layout == .wide, showsSheets else { return .init(leading: 0, bottom: 0) }
        return FloatingSheetMetrics.mapPadding(cardDetent, height: cardHeight, width: FloatingSheetMetrics.width(window: window.width),
                                               safeLeading: safeArea.leading, safeBottom: safeArea.bottom)
    }

    /// The card's trailing edge from the window's leading edge, where the map's bottom-leading attribution sits.
    private var cardTrailing: CGFloat {
        guard layout == .wide, showsSheets else { return 0 }
        return safeArea.leading + FloatingSheetMetrics.margin + FloatingSheetMetrics.width(window: window.width)
    }

    private var wideSettingsPresented: Binding<Bool> {
        Binding(get: { layout == .wide && router.isSettingsOpen }, set: { if !$0 { router.home() } })
    }

    /// The route, the content stack and the search query live in the router and stores, so only the height maps
    /// across: peek, half and full to the same on the other side.
    private func switchLayout(from old: LayoutMode, to new: LayoutMode) {
        MapStore.shared.isWide = new == .wide
        if new == .wide {
            cardDetent = sheetDetent == .large ? .full : sheetDetent == .half ? .half : .peek
        } else if old != new {
            sheetDetent = switch cardDetent {
            case .peek: .peek
            case .half: .half
            case .full: .large
            }
        }
    }

    private var isCardRaised: Bool { layout == .wide ? cardDetent != .peek : sheetDetent != .peek }

    /// ⌥⌘S: between peek and half, as the web's `s` shows and hides its panel.
    private func toggleCard() {
        withAnimation(.smooth) {
            if layout == .wide {
                cardDetent = cardDetent == .peek ? .half : .peek
            } else {
                sheetDetent = sheetDetent == .peek ? .half : .peek
            }
        }
    }

    private var controlsVisible: Bool {
        switch container {
        case .dashboard, .contentSheet: layout == .wide || sheetDetent == .peek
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

    #if DEBUG
    private func launchPalette() {
        guard let palette = LaunchOptions.palette else { return }
        Task {
            try? await Task.sleep(for: .seconds(2))
            commands.openPalette()
            if let command = CommandCatalog.commands().first(where: { $0.id == palette }) { commands.choose(command) }
            commands.query = LaunchOptions.paletteQuery ?? ""
        }
    }
    #endif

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
