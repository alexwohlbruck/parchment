import SwiftUI

/// The wide layout's sheet (24b), as Apple Maps on iPad: a floating card at the bottom-leading corner with the phone
/// sheet's peek, half and full heights. One navigation stack holds the dashboard at its root and every content view
/// pushed on it; the card grows upward from the search row.
struct FloatingSheet: View {
    @Binding var detent: FloatingSheetMetrics.Detent
    var width: CGFloat
    /// The tallest the card can be: the window less the safe area and margins.
    var available: CGFloat
    /// The card's height as drawn, for the map's padding.
    var onHeight: (CGFloat) -> Void

    @State private var dragStart: CGFloat?
    @State private var dragHeight: CGFloat?
    /// Where the dashboard rested before a content view raised the card.
    @State private var restingDetent: FloatingSheetMetrics.Detent?
    @State private var libraryBottom: CGFloat?
    @Namespace private var pushZoom
    @Environment(\.accessibilityReduceTransparency) private var reduceTransparency
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    private let router = Router.shared
    private let sheets = SheetStore.shared
    private static let corner: CGFloat = 26
    /// A drag that starts within this distance of the top moves the card rather than scrolling its content.
    private static let handleZone: CGFloat = 56

    var body: some View {
        let heights = heights
        let height = dragHeight ?? heights[detent]
        NavigationStack(path: path) {
            DashboardHome(isCollapsed: detent == .peek && dragHeight == nil, isHalf: detent == .half,
                          onSearchFocus: { set(.full) }, onLibraryBottom: { libraryBottom = $0 })
                .toolbar(.hidden, for: .navigationBar)
                .containerBackground(.clear, for: .navigation)
                .navigationDestination(for: AppRoute.self) { route in
                    MapRouteView(route: route)
                        .toolbarTitleDisplayMode(.inlineLarge)
                        .containerBackground(.clear, for: .navigation)
                        .pushZoomTransition(for: route, in: pushZoom)
                }
        }
        .environment(\.pushZoomNamespace, pushZoom)
        .overlay(alignment: .topTrailing) {
            if router.isContentOpen { SheetCloseButton() }
        }
        .frame(width: width, height: height, alignment: .top)
        .background { background }
        .clipShape(.rect(cornerRadius: Self.corner, style: .continuous))
        .overlay(alignment: .top) { grabber }
        .shadow(color: .black.opacity(0.12), radius: 16, y: 4)
        .simultaneousGesture(drag(heights))
        .accessibilityElement(children: .contain)
        .accessibilityAction(.escape) { router.isContentOpen ? (router.canGoBack ? router.back() : router.home()) : set(.peek) }
        .frame(maxHeight: .infinity, alignment: .bottom)
        .onChange(of: height, initial: true) { _, height in onHeight(height) }
        .onChange(of: router.isContentOpen, initial: true) { _, open in
            if open {
                if restingDetent == nil { restingDetent = detent }
                set(.half)
            } else if let restingDetent {
                set(restingDetent)
                self.restingDetent = nil
            }
        }
        .onChange(of: router.route) { _, route in
            if route.container == .contentSheet { set(.half) }
        }
        .onChange(of: sheets.contentDetentRequest) { _, request in
            guard let request, let index = router.route.sheet.snapPoints.firstIndex(of: request.point) else { return }
            set(FloatingSheetMetrics.Detent(rawValue: min(index, 2)) ?? .half)
        }
    }

    /// The dashboard's heights, or the open content view's, from the same snap points the phone sheets use.
    private var heights: FloatingSheetMetrics.Heights {
        guard router.isContentOpen else {
            return .init(peek: MobileNavigation.peekHeight, half: libraryBottom.map { $0 + MobileNavigation.inset }, available: available)
        }
        let route = router.route
        var points = route.sheet.snapPoints
        if route.sheet.measuresPeek, let peek = sheets.measuredPeek[route] { points[0] = .height(peek) }
        func resolve(_ point: SheetMeta.SnapPoint) -> CGFloat {
            switch point {
            case .height(let height): height
            case .fraction(let fraction): available * fraction
            }
        }
        return .init(peek: resolve(points[0]), half: points.count > 2 ? resolve(points[1]) : nil, available: available)
    }

    @ViewBuilder
    private var background: some View {
        if reduceTransparency {
            Color(uiColor: .systemBackground)
        } else {
            Color.clear.glassEffect(.regular, in: .rect(cornerRadius: Self.corner, style: .continuous))
        }
    }

    /// The system sheet's grabber: tap to step up (and back down from full), adjustable for VoiceOver. Its 44 pt
    /// target straddles the card's top edge, so it doesn't cover the search row or the page's bar buttons.
    private var grabber: some View {
        Capsule()
            .fill(.tertiary)
            .frame(width: 36, height: 5)
            .padding(.bottom, 6)
            .frame(width: 88, height: 44, alignment: .bottom)
            .contentShape(.rect)
            .offset(y: -33)
            .onTapGesture { set(detent == .full ? .half : detent.raised) }
            .accessibilityElement()
            .accessibilityLabel(Text(detent == .full ? "general.collapse" : "general.expand"))
            .accessibilityAddTraits(.isButton)
            .accessibilityAction { set(detent == .full ? .half : detent.raised) }
            .accessibilityAdjustableAction { direction in
                switch direction {
                case .increment: set(detent.raised)
                case .decrement: set(detent.lowered)
                @unknown default: break
                }
            }
    }

    private func drag(_ heights: FloatingSheetMetrics.Heights) -> some Gesture {
        DragGesture(minimumDistance: 10, coordinateSpace: .global)
            .onChanged { value in
                guard detent == .peek || dragStart != nil || value.startLocation.y - cardTop(heights) < Self.handleZone else { return }
                guard abs(value.translation.height) > abs(value.translation.width) || dragStart != nil else { return }
                let start = dragStart ?? heights[detent]
                dragStart = start
                dragHeight = min(max(start - value.translation.height, heights.peek * 0.8), heights.full)
            }
            .onEnded { value in
                guard let start = dragStart else { return }
                let projected = start - value.predictedEndTranslation.height
                dragStart = nil
                withAnimation(reduceMotion ? nil : .smooth) {
                    dragHeight = nil
                    detent = heights.settle(projected: projected)
                }
            }
    }

    /// The card's top in global coordinates, read from the height: it's anchored at the bottom.
    private func cardTop(_ heights: FloatingSheetMetrics.Heights) -> CGFloat {
        MapStore.shared.screenHeight - MapStore.shared.bottomInset - FloatingSheetMetrics.margin - heights[detent]
    }

    private func set(_ next: FloatingSheetMetrics.Detent) {
        withAnimation(reduceMotion ? nil : .smooth) { detent = next }
    }

    /// The content views pushed above the dashboard, so back and the edge swipe pop the router too.
    private var path: Binding<[AppRoute]> {
        Binding(get: { router.contentStack }, set: { router.contentStack = $0 })
    }
}
