import SwiftUI

/// The sheet over the dashboard that holds every map content view, as `Map.vue`'s mobile `BottomSheet`.
struct ContentSheet: View {
    @Bindable private var router = Router.shared
    @State private var detent: PresentationDetent

    private let map = MapStore.shared

    init() {
        _detent = State(initialValue: Router.shared.route.sheet.initial.detent)
    }

    var body: some View {
        let meta = router.route.sheet
        NavigationStack(path: path) {
            page(router.contentStack.first ?? .map)
                .navigationDestination(for: AppRoute.self, destination: page)
        }
        .presentationDetents(Set(meta.snapPoints.map(\.detent)), selection: $detent)
        .presentationBackgroundInteraction(.enabled(upThrough: meta.lastBelowFull.detent))
        .presentationDragIndicator(.visible)
        .interactiveDismissDisabled(!meta.dismissable)
        .onChange(of: router.route) { _, route in
            if route.container == .contentSheet { detent = route.sheet.initial.detent }
        }
        .onGeometryChange(for: CGFloat.self) { $0.frame(in: .global).minY } action: { top in
            map.contentSheetTop = top
        }
        .onDisappear { map.contentSheetTop = nil }
        .layerSelectorSheet()
    }

    private func page(_ route: AppRoute) -> some View {
        MapRouteView(route: route)
            .toolbarTitleDisplayMode(.inlineLarge)
            .sheetActionButtons()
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
