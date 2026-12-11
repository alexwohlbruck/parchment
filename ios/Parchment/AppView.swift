import SwiftUI

struct AppView: View {
    @Environment(WindowScope.self) private var scope
    @Environment(MapStore.self) private var map
    @Environment(MapToolsStore.self) private var mapTools
    @State private var sheetDetent = AppView.initialDetent
    @State private var cardDetent = FloatingSheetMetrics.Detent.peek
    @State private var cardHeight: CGFloat = 0
    @State private var window = CGSize.zero
    /// How far the keyboard rises into the window: the card stands on it, which leaves a phone on its side little room.
    @State private var keyboardCover: CGFloat = 0
    /// The card's container in global coordinates, to measure the keyboard against.
    @State private var cardArea = CGRect.zero
    @State private var keyboardTop: CGFloat?
    @State private var safeArea = EdgeInsets()
    @Environment(\.scenePhase) private var scenePhase
    @Environment(\.horizontalSizeClass) private var sizeClass
    @Environment(\.verticalSizeClass) private var verticalSizeClass
    /// The Mac window's card width and height, brought back when the window is (24g).
    @SceneStorage("cardWidth") private var macCardWidth = Double(FloatingSheetMetrics.regularWidth)
    @SceneStorage("cardDetent") private var restoredDetent = FloatingSheetMetrics.Detent.peek.rawValue

    private let auth = AuthStore.shared
    private let servers = ServerStore.shared
    @Environment(Router.self) private var router
    private let bootstrap = AuthBootstrap.shared
    @Environment(CommandStore.self) private var commands

    var body: some View {
        Group {
            if isGallery {
                galleryRoute
            } else if auth.isSignedIn, auth.needsOnboarding {
                OnboardingScreen()
            } else if auth.isSignedIn {
                StreetViewLayout { MapView(controlsVisible: controlsVisible) }
                    .overlay {
                        Color.clear.allowsHitTesting(false)
                            .onGeometryChange(for: CGRect.self) { $0.frame(in: .global) } action: { cardArea = $0 }
                            .ignoresSafeArea(.keyboard)
                    }
                    .overlay(alignment: .bottomLeading) { card.ignoresSafeArea(.keyboard) }
                    .onReceive(NotificationCenter.default.publisher(for: UIResponder.keyboardWillChangeFrameNotification)) { note in
                        keyboardTop = (note.userInfo?[UIResponder.keyboardFrameEndUserInfoKey] as? CGRect)?.minY
                    }
                    .onReceive(NotificationCenter.default.publisher(for: UIResponder.keyboardWillHideNotification)) { _ in keyboardTop = nil }
                    .onChange(of: KeyboardCover(top: keyboardTop, area: cardArea), initial: true) { _, cover in keyboardCover = cover.height }
                    .overlay { fullScreenRoute }
                    .overlay(alignment: .top) { RestoreNoticeBanner() }
                    .overlay(alignment: .top) {
                        if ![.immersive, .hiddenUI].contains(router.route.container) { GuidanceReturnBar() }
                    }
                    .background { SlashShortcut() }
                    .onChange(of: commands.isPaletteOpen || commands.confirmingSignOut) { _, visible in
                        CommandPaletteWindow.update(visible: visible, in: scope)
                    }
                    .aboutSheet(when: !showsSheets)
                    .sheet(isPresented: .constant(showsSheets && !layout.usesCard)) {
                        MobileNavigation(detent: $sheetDetent)
                    }
                    .onGeometryChange(for: CGSize.self) { $0.size } action: { window = $0 }
                    .onGeometryChange(for: EdgeInsets.self) { $0.safeAreaInsets } action: { safeArea = $0 }
                    .onChange(of: layout, initial: true) { old, new in switchLayout(from: old, to: new) }
                    .onChange(of: cardPadding, initial: true) { _, padding in
                        map.leadingCover = padding.leading
                        map.floatingBottomCover = padding.bottom
                    }
                    .onChange(of: cardTrailing, initial: true) { _, trailing in map.floatingCardTrailing = trailing }
                    .onChange(of: commands.cardToggleRequest) { toggleCard() }
                    .onChange(of: isCardRaised, initial: true) { _, raised in commands.isCardRaised = raised }
                    .modifier(MacMapWindow(detent: $restoredDetent, cardDetent: $cardDetent))
                    .modifier(GuidanceElsewhereDialog())
            } else if router.route.isPublicLink {
                PublicLinkShell()
            } else {
                SignInView()
            }
        }
        .tint(Theme.primary)
        .environment(\.layoutMode, layout)
        .environment(\.isNarrowWindow, CompactWidth.isNarrow(window.width))
        .onAppear {
            #if DEBUG
            LaunchTiming.mark("app appeared")
            launchPalette()
            WindowSnapshot.scheduleIfRequested()
            if LaunchOptions.about != nil { AboutStore.shared.isOpen = true }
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
            guard WindowRegistry.shared.guidanceScope === scope else { return }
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
        .onChange(of: showsMap, initial: true) { _, map in
            if !map { LaunchCover.lift() }
        }
    }

    /// How much of the card's container the keyboard covers; none when the container already stops above it.
    private struct KeyboardCover: Equatable {
        var top: CGFloat?
        var area: CGRect

        var height: CGFloat { top.map { max(0, area.maxY - $0) } ?? 0 }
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

    private var layout: LayoutMode {
        LayoutMode(regularWidth: sizeClass == .regular, compactHeight: verticalSizeClass == .compact || LayoutMode.isCompactHeight(window))
    }

    private var cardWidth: CGFloat {
        AppPlatform.isMac
            ? FloatingSheetMetrics.resizedWidth(macCardWidth, window: window.width)
            : FloatingSheetMetrics.width(window: window, layout: layout)
    }

    /// The wide layout's floating card at the bottom-leading corner; hidden with the sheets on immersive routes.
    @ViewBuilder
    private var card: some View {
        if layout.usesCard, showsSheets {
            let margin = FloatingSheetMetrics.margin
            FloatingSheet(detent: $cardDetent, width: cardWidth,
                          available: max(0, (cardArea.height > 0 ? cardArea.height : window.height) - keyboardCover - margin * 2), onHeight: { cardHeight = $0 })
                .overlay(alignment: .bottomTrailing) {
                    if AppPlatform.isMac { CardResizeHandle(width: $macCardWidth, window: window.width).frame(height: cardHeight) }
                }
                .padding(margin)
                .padding(.bottom, keyboardCover)
                // On the card rather than the root, whose phone sheet would block a second presentation there.
                .sheet(isPresented: wideSettingsPresented) {
                    SettingsView()
                        .presentationSizing(.page)
                        .accessibilityAction(.escape) { router.home() }
                        .syncQueueSheet()
                        .aboutSheet()
                }
                .droppedPinCard(when: !router.isSettingsInline && mapTools.activeTool == .none)
                .mapToolSheet(when: !router.isSettingsInline)
                .syncQueueSheet(when: !router.isSettingsInline)
                .aboutSheet(when: !router.isSettingsInline)
        }
    }

    private var cardPadding: FloatingSheetMetrics.MapPadding {
        guard layout.usesCard, showsSheets else { return .init(leading: 0, bottom: 0) }
        return FloatingSheetMetrics.mapPadding(cardDetent, height: cardHeight, width: cardWidth,
                                               safeLeading: safeArea.leading, safeBottom: safeArea.bottom)
    }

    /// The card's trailing edge from the window's leading edge, where the map's bottom-leading attribution sits.
    private var cardTrailing: CGFloat {
        guard layout.usesCard, showsSheets else { return 0 }
        return safeArea.leading + FloatingSheetMetrics.margin + cardWidth
    }

    private var wideSettingsPresented: Binding<Bool> {
        Binding(get: { layout.usesCard && router.isSettingsInline }, set: { if !$0 { router.home() } })
    }

    /// The route, the content stack and the search query live in the router and stores, so only the height maps
    /// across: peek, half and full to the same on the other side.
    private func switchLayout(from old: LayoutMode, to new: LayoutMode) {
        map.layout = new
        // Between the landscape card and the wide one the card itself carries over.
        if new.usesCard, old.usesCard, old != new { return }
        if new.usesCard {
            cardDetent = sheetDetent == .large ? .full : sheetDetent == .half ? .half : .peek
        } else if old.usesCard {
            sheetDetent = switch cardDetent {
            case .peek: .peek
            case .half: .half
            case .full: .large
            }
        }
    }

    private var isCardRaised: Bool { layout.usesCard ? cardDetent != .peek : sheetDetent != .peek }

    /// ⌥⌘S: between peek and half, as the web's `s` shows and hides its panel.
    private func toggleCard() {
        withAnimation(.smooth) {
            if layout.usesCard {
                cardDetent = cardDetent == .peek ? .half : .peek
            } else {
                sheetDetent = sheetDetent == .peek ? .half : .peek
            }
        }
    }

    private var controlsVisible: Bool {
        switch container {
        case .dashboard, .contentSheet: layout.usesCard || sheetDetent == .peek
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

    private var showsMap: Bool { !isGallery && auth.isSignedIn && !auth.needsOnboarding }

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
        return AppStore.shared.homeSheetStart == .library && WindowRegistry.shared.active.router.route == .map ? .half : .peek
    }
}

/// The Mac card's trailing edge, dragged to widen or narrow it as Maps' sidebar (24g).
private struct CardResizeHandle: View {
    @Binding var width: Double
    var window: CGFloat
    @State private var dragStart: Double?

    var body: some View {
        Capsule()
            .fill(.secondary.opacity(0.5))
            .frame(width: 4, height: 36)
            .frame(maxHeight: .infinity)
            .frame(width: 12)
            .contentShape(.rect)
            .hoverEffect(.highlight)
            .offset(x: 6)
            .gesture(DragGesture(minimumDistance: 1)
                .onChanged { drag in
                    let start = dragStart ?? width
                    dragStart = start
                    width = resized(start + drag.translation.width)
                }
                .onEnded { _ in dragStart = nil })
            .accessibilityElement()
            .accessibilityLabel("navigation.panelWidth")
            .accessibilityValue(Text(verbatim: "\(Int(width))"))
            .accessibilityAdjustableAction { direction in
                width = resized(width + (direction == .increment ? 40 : -40))
            }
    }

    private func resized(_ value: Double) -> Double {
        Double(FloatingSheetMetrics.resizedWidth(value, window: window))
    }
}

/// The Mac's map window (24g): its minimum size and toolbar, Settings opening in its own window, and the card height
/// saved as it changes and reopened when the window comes back.
private struct MacMapWindow: ViewModifier {
    @Binding var detent: Int
    @Binding var cardDetent: FloatingSheetMetrics.Detent
    @State private var restored = false
    @Environment(\.openWindow) private var openWindow
    @Environment(WindowScope.self) private var scope
    private let settings = Router.settingsWindow

    func body(content: Content) -> some View {
        if AppPlatform.isMac {
            content
                .macWindow(minimum: CGSize(width: 800, height: 600), toolbar: true)
                .onChange(of: settings.isSettingsOpen, initial: true) { _, open in
                    if open, !SettingsWindow.isOpen, WindowRegistry.shared.active === scope { openWindow(id: SettingsWindow.id) }
                }
                .onAppear(perform: restore)
                .onChange(of: cardDetent) { _, next in if restored { detent = next.rawValue } }
        } else {
            content
        }
    }

    private func restore() {
        defer { restored = true }
        guard !restored else { return }
        if let saved = FloatingSheetMetrics.Detent(rawValue: detent) { cardDetent = saved }
    }
}

/// Start in a window while guidance runs in another: move guidance here, or go to the window running it.
private struct GuidanceElsewhereDialog: ViewModifier {
    @Environment(WindowScope.self) private var scope
    private let starter = GuidanceStarter.shared

    func body(content: Content) -> some View {
        content.confirmationDialog("guidance.otherWindow.title", isPresented: presented, titleVisibility: .visible) {
            Button("guidance.otherWindow.moveHere") { starter.moveHandoff() }
            Button("guidance.otherWindow.show") { starter.showRunning() }
        }
    }

    private var presented: Binding<Bool> {
        Binding(get: { starter.handoff?.requester === scope }, set: { if !$0, starter.handoff?.requester === scope { starter.dismissHandoff() } })
    }
}
