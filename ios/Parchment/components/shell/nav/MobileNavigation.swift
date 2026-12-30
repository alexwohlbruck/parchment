import SwiftUI

extension PresentationDetent {
    static let peek = Self.custom(DashboardPeekDetent.self)
    static let half = Self.custom(DashboardHalfDetent.self)
}

/// The dashboard's peek shows the search row, which grows with Dynamic Type.
struct DashboardPeekDetent: CustomPresentationDetent {
    @MainActor static var searchHeight: CGFloat?

    static func height(in context: Context) -> CGFloat? {
        MainActor.assumeIsolated { MobileNavigation.peekHeight }
    }
}

/// The dashboard's half height rests just below the library section, as the web's does.
struct DashboardHalfDetent: CustomPresentationDetent {
    @MainActor static var libraryBottom: CGFloat?

    static func height(in context: Context) -> CGFloat? {
        MainActor.assumeIsolated { libraryBottom.map { $0 + MobileNavigation.inset } } ?? context.maxDetentValue / 2
    }
}

/// The persistent sheet over the map, hosting the dashboard. Content views and Settings stack above it.
struct MobileNavigation: View {
    @Environment(MapStore.self) private var map
    @Environment(MapToolsStore.self) private var mapTools
    @Environment(SheetZoom.self) private var zoomStore
    static let inset: CGFloat = 12
    static let searchHeight: CGFloat = 48
    static var peekHeight: CGFloat { (DashboardPeekDetent.searchHeight ?? searchHeight) + inset * 2 }

    @Binding var detent: PresentationDetent
    /// Where the dashboard was before a content view sent it down to peek.
    @State private var restingDetent: PresentationDetent?
    @Namespace private var zoom

    @Environment(Router.self) private var router

    var body: some View {
        NavigationStack {
            DashboardHome(
                isCollapsed: detent == .peek,
                isHalf: detent == .half,
                onSearchFocus: { detent = .large },
                onLibraryBottom: { DashboardHalfDetent.libraryBottom = $0 }
            )
            .dashboardAccountBar()
        }
        .environment(\.sheetZoomNamespace, zoom)
        .sheetDetents([.peek, .half, .large], selection: $detent)
        .presentationDragIndicator(.hidden)
        .onGeometryChange(for: CGFloat.self) { $0.frame(in: .global).minY } action: { map.dashboardSheetTop = $0 }
        .onDisappear { map.dashboardSheetTop = nil }
        .presentationBackgroundInteraction(.enabled(upThrough: .half))
        .interactiveDismissDisabled()
        .layerSelectorSheet(when: !router.isContentOpen && !router.isSettingsOpen)
        .droppedPinCard(when: !router.isContentOpen && !router.isSettingsOpen && mapTools.activeTool == .none)
        .mapToolSheet(when: !router.isContentOpen && !router.isSettingsOpen)
        .syncQueueSheet(when: !router.isContentOpen && !router.isSettingsOpen)
        .aboutSheet(when: !router.isContentOpen && !router.isSettingsOpen)
        .sheet(isPresented: contentPresented) {
            ContentSheet(route: router.route)
                .syncQueueSheet()
                .aboutSheet()
                .sheetZoomTransition(in: zoom)
        }
        .sheet(isPresented: settingsPresented) {
            SettingsView()
                .accessibilityAction(.escape) { router.home() }
                .syncQueueSheet()
                .aboutSheet()
        }
        .onChange(of: router.isContentOpen, initial: true) { _, open in
            if open {
                if restingDetent == nil { restingDetent = detent }
                collapseUnderContent()
            } else if let restingDetent {
                detent = restingDetent
                self.restingDetent = nil
            }
        }
    }

    /// A zoom takes its source row's frame as the presentation begins, so the dashboard drops alongside the zoom from then.
    private func collapseUnderContent() {
        guard zoomStore.sourceID != nil else { detent = .peek; return }
        zoomStore.whenPresenting {
            if router.isContentOpen { detent = .peek }
        }
    }

    private var contentPresented: Binding<Bool> {
        Binding(
            get: { router.isContentOpen },
            // Guidance, the route preview and street view take the sheets away without closing what they show.
            set: { if !$0, ![.immersive, .hiddenUI].contains(router.route.container) { router.home() } }
        )
    }

    private var settingsPresented: Binding<Bool> {
        Binding(
            get: { router.isSettingsOpen },
            set: { if !$0 { router.home() } }
        )
    }
}
