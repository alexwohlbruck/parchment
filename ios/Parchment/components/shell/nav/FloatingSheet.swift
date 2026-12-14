import SwiftUI

/// The wide layout's sheet (24b), as Apple Maps on iPad: a floating card at the bottom-leading corner with the phone
/// sheet's peek, half and full heights. One navigation stack holds the dashboard at its root and every content view
/// pushed on it; the card grows upward from the search row.
struct FloatingSheet: View {
    @Environment(MapStore.self) private var map
    @Environment(\.layoutMode) private var layout
    @Binding var detent: FloatingSheetMetrics.Detent
    var width: CGFloat
    /// The tallest the card can be: the window less the safe area and margins.
    var available: CGFloat
    /// Held at full and not draggable, as below a tabletop fold; the detent it rested at is kept for when it's freed.
    var pinned = false

    @State private var dragStart: CGFloat?
    @State private var dragHeight: CGFloat?
    /// The content's scroll is moving the card, so the handle's drag leaves it alone.
    @State private var dragByContent = false
    /// Content that doesn't scroll moves the card from anywhere, as a sheet's does.
    @State private var touchInList = false
    /// Where the dashboard rested before a content view raised the card.
    @State private var restingDetent: FloatingSheetMetrics.Detent?
    @State private var libraryBottom: CGFloat?
    @Namespace private var pushZoom
    @Environment(\.accessibilityReduceTransparency) private var reduceTransparency
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    @Environment(Router.self) private var router
    @Environment(SheetStore.self) private var sheets
    private static let corner: CGFloat = 26
    /// A drag that starts within this distance of the top moves the card rather than scrolling its content.
    private static let handleZone: CGFloat = 56

    var body: some View {
        let heights = heights
        let height = pinned ? heights.full : dragHeight ?? heights[detent]
        NavigationStack(path: path) {
            DashboardHome(isCollapsed: !pinned && detent == .peek && dragHeight == nil, isHalf: !pinned && detent == .half,
                          onSearchFocus: { set(.full) }, onLibraryBottom: { libraryBottom = $0 })
                .toolbar(.hidden, for: .navigationBar)
                .containerBackground(.clear, for: .navigation)
                .navigationDestination(for: AppRoute.self) { route in
                    MapRouteView(route: route)
                        .onGeometryChange(for: CGFloat.self) { $0.safeAreaInsets.top } action: { sheets.noteBar($0, for: route) }
                        .sheetCloseToolbar()
                        .toolbarTitleDisplayMode(.inlineLarge)
                        .containerBackground(.clear, for: .navigation)
                        .pushZoomTransition(for: route, in: pushZoom)
                }
        }
        .safeAreaPadding(.bottom, FloatingSheetMetrics.bottomRoom(safeBottom: map.bottomInset))
        .environment(\.pushZoomNamespace, pushZoom)
        .environment(\.pageSurface, reduceTransparency ? AnyShapeStyle(Color(.systemBackground)) : AnyShapeStyle(.clear))
        .environment(\.groupedPageSurface, reduceTransparency ? AnyShapeStyle(Color(.systemGroupedBackground)) : AnyShapeStyle(.clear))
        .frame(width: width, height: height, alignment: .top)
        .background { background }
        .clipShape(.rect(cornerRadius: Self.corner, style: .continuous))
        .overlay(alignment: .top) { if !pinned { grabber } }
        .shadow(color: .black.opacity(0.12), radius: 16, y: 4)
        .simultaneousGesture(drag(heights), isEnabled: !pinned)
        .gesture(CardScrollGesture(actions: scrollActions(heights)))
        .accessibilityElement(children: .contain)
        .accessibilityAction(.escape) { router.isContentOpen ? (router.canGoBack ? router.back() : router.home()) : set(.peek) }
        .frame(maxHeight: .infinity, alignment: .bottom)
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
        .lowersToPeekAtLaunch { if router.isContentOpen { set(.peek) } }
        .onChange(of: sheets.contentDetentRequest) { _, request in
            guard let request, let index = router.route.sheet.snapPoints.firstIndex(of: request.point) else { return }
            set(FloatingSheetMetrics.Detent(rawValue: min(index, 2)) ?? .half)
        }
    }

    /// The dashboard's heights, or the open content view's, from the same snap points the phone sheets use.
    private var heights: FloatingSheetMetrics.Heights {
        guard router.isContentOpen else {
            return .init(peek: MobileNavigation.peekHeight, half: libraryBottom.map { $0 + MobileNavigation.inset }, available: available,
                         wide: layout == .wide)
        }
        let route = router.route
        var points = route.sheet.snapPoints
        if route.sheet.measuresPeek, let peek = sheets.measuredPeek[route] {
            points[0] = .height(peek)
        } else if case .height(let peek) = points[0] {
            points[0] = .height(SheetPeek.clearingBar(sheets.barHeight[route], peek: peek,
                                                      below: FloatingSheetMetrics.bottomRoom(safeBottom: map.bottomInset), limit: available / 2))
        }
        func resolve(_ point: SheetMeta.SnapPoint) -> CGFloat {
            switch point {
            case .height(let height): height
            case .fraction(let fraction): available * fraction
            }
        }
        return .init(peek: resolve(points[0]), half: points.count > 2 ? resolve(points[1]) : nil, available: available, wide: layout == .wide)
    }

    @ViewBuilder
    private var background: some View {
        if reduceTransparency {
            Color(uiColor: .systemBackground)
        } else {
            Color.clear.glassEffect(.regular, in: .rect(cornerRadius: Self.corner, style: .continuous))
        }
    }

    /// An invisible handle over the card's top edge: tap to step up (and back down from full), adjustable for
    /// VoiceOver. The card has no drawn grabber, as Apple Maps' iPad card at its compact heights.
    private var grabber: some View {
        Color.clear
            .frame(width: 88, height: 22)
            .contentShape(.rect)
            .offset(y: -11)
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
                guard !dragByContent else { return }
                guard detent == .peek || dragStart != nil || !touchInList
                        || value.startLocation.y - cardTop(heights) < Self.handleZone else { return }
                guard abs(value.translation.height) > abs(value.translation.width) || dragStart != nil else { return }
                if dragStart == nil { dragStart = heights[detent] }
                move(by: value.translation.height, heights)
            }
            .onEnded { value in
                guard !dragByContent, let start = dragStart else { return }
                settle(heights.settle(projected: start - value.predictedEndTranslation.height))
            }
    }

    /// Drags in the content below the handle, above peek: the card takes them before the list scrolls (02).
    private func scrollActions(_ heights: FloatingSheetMetrics.Heights) -> CardScrollGesture.Actions {
        .init(
            touched: { if touchInList != $0 { touchInList = $0 } },
            owns: { !pinned && detent != .peek && $0.y - cardTop(heights) >= Self.handleZone },
            canExpand: { detent != .full },
            canShrink: { detent != .peek },
            begin: { _ in
                dragByContent = true
                dragStart = heights[detent]
            },
            change: { move(by: $0, heights) },
            end: { expanding, velocity in
                guard dragStart != nil else { return }
                settle(heights.settleScroll(from: detent, height: dragHeight ?? heights[detent], expanding: expanding, velocity: velocity))
            })
    }

    /// Follows a drag by its vertical translation, kept between just under peek and full.
    private func move(by translation: CGFloat, _ heights: FloatingSheetMetrics.Heights) {
        dragHeight = min(max((dragStart ?? heights[detent]) - translation, heights.peek * 0.8), heights.full)
    }

    private func settle(_ next: FloatingSheetMetrics.Detent) {
        dragStart = nil
        dragByContent = false
        withAnimation(reduceMotion ? nil : .smooth) {
            dragHeight = nil
            detent = next
        }
    }

    /// The card's top in global coordinates, read from the height: it's anchored at the bottom.
    private func cardTop(_ heights: FloatingSheetMetrics.Heights) -> CGFloat {
        map.screenHeight - FloatingSheetMetrics.margin - heights[detent]
    }

    private func set(_ next: FloatingSheetMetrics.Detent) {
        withAnimation(reduceMotion ? nil : .smooth) { detent = next }
    }

    /// The content views pushed above the dashboard, so back and the edge swipe pop the router too.
    private var path: Binding<[AppRoute]> {
        Binding(get: { router.contentStack }, set: { router.contentStack = $0 })
    }
}
