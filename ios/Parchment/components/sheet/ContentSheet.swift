import SwiftUI

/// The sheet over the dashboard that holds every map content view, as `Map.vue`'s mobile `BottomSheet`.
struct ContentSheet: View {
    @Environment(MapToolsStore.self) private var mapTools
    @Environment(SheetZoom.self) private var zoom
    @Environment(Router.self) private var router
    @State private var detent: PresentationDetent
    @Namespace private var pushZoom

    @Environment(MapStore.self) private var map
    @Environment(SheetStore.self) private var sheets

    init(route: AppRoute) {
        _detent = State(initialValue: Self.launchDetent(route) ?? route.sheet.initial.detent)
    }

    /// `--sheet` opens a content view at that height too, for screenshots; `peek` lowers it once it has measured itself.
    private static func launchDetent(_ route: AppRoute) -> PresentationDetent? {
        #if DEBUG
        switch LaunchOptions.sheet {
        case "full": return .large
        default: break
        }
        #endif
        return nil
    }

    var body: some View {
        let meta = router.route.sheet
        let snapPoints = snapPoints(router.route)
        NavigationStack(path: path) {
            page(router.contentStack.first ?? .map)
                .navigationDestination(for: AppRoute.self, destination: page)
        }
        .sheetDetents(snapPoints.map(\.detent), selection: $detent)
        .presentationBackgroundInteraction(.enabled(upThrough: meta.lastBelowFull.detent))
        .presentationDragIndicator(.visible)
        .lowersToPeekAtLaunch { detent = self.snapPoints(router.route)[0].detent }
        .interactiveDismissDisabled(!meta.dismissable)
        .onChange(of: router.route) { _, route in
            if route.container == .contentSheet { detent = route.sheet.initial.detent }
        }
        .onChange(of: router.contentStack) { _, stack in zoom.keep(stack) }
        .environment(\.pushZoomNamespace, pushZoom)
        .accessibilityAction(.escape) { router.canGoBack ? router.back() : router.home() }
        .onChange(of: snapPoints[0]) { old, new in
            if detent == old.detent { detent = new.detent }
        }
        .onChange(of: sheets.contentDetentRequest) { _, request in
            if let request, snapPoints.contains(request.point) { withAnimation(.smooth) { detent = request.point.detent } }
        }
        .onGeometryChange(for: CGFloat.self) { $0.frame(in: .global).minY } action: { top in
            map.contentSheetTop = top
        }
        .onDisappear { map.contentSheetTop = nil }
        .layerSelectorSheet()
        .droppedPinCard(when: mapTools.activeTool == .none)
        .mapToolSheet()
    }

    /// The route's heights, with its measured peek in place of the first once it has one.
    private func snapPoints(_ route: AppRoute) -> [SheetMeta.SnapPoint] {
        var points = route.sheet.snapPoints
        if route.sheet.measuresPeek, let peek = sheets.measuredPeek[route] {
            points[0] = .height(peek)
        } else if case .height(let peek) = points[0] {
            points[0] = .height(SheetPeek.clearingBar(sheets.barHeight[route], peek: peek, limit: map.screenHeight / 2 - 24))
        }
        return points
    }

    private func page(_ route: AppRoute) -> some View {
        MapRouteView(route: route)
            .onGeometryChange(for: CGFloat.self) { $0.safeAreaInsets.top } action: { sheets.noteBar($0, for: route) }
            .sheetCloseToolbar()
            .toolbarTitleDisplayMode(.inlineLarge)
            .clearsPushedBackground()
            .pushZoomTransition(for: route, in: pushZoom)
    }

    /// The views pushed above the root, so the system back button and swipe pop the router too.
    private var path: Binding<[AppRoute]> {
        Binding(
            get: { Array(router.contentStack.dropFirst()) },
            set: { router.contentStack = Array(router.contentStack.prefix(1)) + $0 }
        )
    }
}

extension SheetMeta {
    /// The tallest height that leaves the map usable behind the sheet.
    var lastBelowFull: SnapPoint {
        snapPoints.last { $0 != .fraction(1) } ?? snapPoints[0]
    }
}

extension SheetMeta.SnapPoint {
    var detent: PresentationDetent {
        switch self {
        case .height(let height): .height(height)
        case .fraction(1): .large
        case .fraction(0.5): .medium
        case .fraction(let fraction): .fraction(fraction)
        }
    }
}
