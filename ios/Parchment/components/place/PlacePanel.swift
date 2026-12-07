import SwiftUI

/// Everything in the place view outside the tabs 10b adds, as `PlacePanel.vue`.
struct PlacePanel: View {
    let place: Place?
    let loading: Bool
    let failure: PlaceStore.Failure?
    let route: AppRoute
    let onRetry: () -> Void

    @State private var isAddressExpanded = Self.launchExpanded("address")
    @State private var isHoursExpanded = Self.launchExpanded("hours")
    @State private var copied: String?
    @State private var copyCount = 0
    @State private var browser: BrowserPage?
    @State private var navigationInset: CGFloat = 0
    @State private var headerBottom: CGFloat = 0
    @State private var widgets = PlaceWidgetsModel()
    @State private var selectedTab: String?
    @State private var isTabBarPinned = false

    init(place: Place?, loading: Bool, failure: PlaceStore.Failure?, route: AppRoute, onRetry: @escaping () -> Void) {
        self.place = place
        self.loading = loading
        self.failure = failure
        self.route = route
        self.onRetry = onRetry
        _selectedTab = State(initialValue: route.placeQuery?.tab)
    }

    private let sheets = SheetStore.shared
    private let map = MapStore.shared

    private static let inset: CGFloat = 16
    /// Below the actions, inside the sheet's floating edge.
    private static let peekMargin: CGFloat = 12

    var body: some View {
        Group {
            if let place {
                content(place)
            } else if loading {
                ScrollView { loadingSkeleton.padding(.vertical, Self.inset) }
            } else {
                unavailable
            }
        }
        .navigationTitle(place.map(PlaceHeader.title) ?? "")
        .environment(\.copyText) { text, message in
            UIPasteboard.general.string = text
            copyCount += 1
            withAnimation(.smooth) { copied = message }
        }
        .environment(\.openInApp) { browser = BrowserPage(url: $0) }
        .sensoryFeedback(.success, trigger: copyCount)
        .overlay(alignment: .bottom) { copyBanner }
        .task(id: copyCount) {
            guard copied != nil else { return }
            try? await Task.sleep(for: .seconds(2))
            withAnimation(.smooth) { copied = nil }
        }
        .fullScreenCover(item: $browser) { SafariView(url: $0.url).ignoresSafeArea() }
    }

    private func content(_ place: Place) -> some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 16, pinnedViews: [.sectionHeaders]) {
                VStack(alignment: .leading, spacing: 12) {
                    PlaceHeader(place: place)
                    PlaceActions(place: place, route: route)
                }
                .padding(.horizontal, Self.inset)
                .onGeometryChange(for: CGFloat.self) { $0.frame(in: .named(Self.space)).maxY } action: { bottom in
                    headerBottom = bottom
                    updatePeek()
                }
                PlaceGlance(place: place).padding(.horizontal, Self.inset)
                if loading {
                    loadingSkeleton
                } else {
                    PlaceGallery(place: place)
                    tabs(place)
                    PlaceSources(place: place).padding(.horizontal, Self.inset)
                }
            }
            .padding(.bottom, Self.inset)
            .coordinateSpace(.named(Self.space))
        }
        .onGeometryChange(for: CGFloat.self) { $0.safeAreaInsets.top } action: {
            navigationInset = $0
            updatePeek()
        }
        .task(id: PlaceWidgetsModel.Request(placeId: place.id, descriptors: place.widgets, complex: query.complex)) {
            await widgets.load(PlaceWidgetsModel.Request(placeId: place.id, descriptors: place.widgets, complex: query.complex))
        }
    }

    // MARK: Tabs

    /// The tab bar shows only when there is more than Overview; a sparse place stays one flat page.
    @ViewBuilder
    private func tabs(_ place: Place) -> some View {
        let tabs = placeTabs(place)
        let active = tabs.contains { $0.id == selectedTab } ? selectedTab ?? PlaceTab.overview : PlaceTab.overview
        Section {
            tabContent(place, tab: active)
                .padding(.horizontal, Self.inset)
        } header: {
            if tabs.count > 1 {
                PlaceTabBar(tabs: tabs, selection: active, isPinned: isTabBarPinned, topExtension: navigationInset, onSelect: selectTab)
                    .onGeometryChange(for: Bool.self) { $0.frame(in: .scrollView).minY <= 0.5 } action: { isTabBarPinned = $0 }
            }
        }
    }

    private func placeTabs(_ place: Place) -> [PlaceTab] {
        var tabs = [PlaceTab(id: PlaceTab.overview, label: String(localized: "place.tabs.overview"))]
        if !place.reviews.isEmpty {
            tabs.append(PlaceTab(id: PlaceTab.reviews, label: String(localized: "place.tabs.reviews"), count: place.reviews.count))
        }
        let widgetTabs = relatedWidgets(place).map { PlaceTab(id: $0.tabId, label: $0.heading, order: $0.tabOrder) }
        return tabs + widgetTabs.sorted { $0.order < $1.order }
    }

    private func relatedWidgets(_ place: Place) -> [RelatedPlacesInfo] {
        widgets.widgets.compactMap { widget in
            guard case .loaded(.related(let data)) = widget.state else { return nil }
            let info = RelatedPlacesInfo(data: data, placeName: place.name?.value.nilIfEmpty)
            return info.hasResults ? info : nil
        }
    }

    @ViewBuilder
    private func tabContent(_ place: Place, tab: String) -> some View {
        switch tab {
        case PlaceTab.reviews:
            ReviewsSection(place: place)
        case PlaceTab.overview:
            VStack(alignment: .leading, spacing: 20) {
                DetailsList(place: place, isAddressExpanded: $isAddressExpanded, isHoursExpanded: $isHoursExpanded)
                PlaceWidgets(place: place, widgets: widgets.widgets, onSelectTab: selectTab)
                PlaceCollections(place: place)
                BrandSeeAllChip(place: place)
                NearbyCategories(place: place)
            }
        default:
            if let widget = widgets.widgets.first(where: { RelatedPlacesInfo.tabId($0) == tab }),
               case .loaded(.related(let data)) = widget.state {
                RelatedPlacesTab(data: data, params: widget.descriptor.query).id(tab)
            }
        }
    }

    /// Replaces the route's `tab` query: no history entry, and Overview drops it.
    private func selectTab(_ id: String) {
        selectedTab = id
        Router.shared.setQuery(PlaceQuery(tab: id == PlaceTab.overview ? nil : id, complex: query.complex), for: route)
    }

    private var query: PlaceQuery { route.placeQuery ?? PlaceQuery() }

    private static let space = "place-panel"

    private static func launchExpanded(_ row: String) -> Bool {
        #if DEBUG
        LaunchOptions.expand?.split(separator: ",").contains { $0 == row } ?? false
        #else
        false
        #endif
    }

    /// The peek fits the header and actions under the sheet's chrome, at least 24 points below half. A height
    /// detent's sheet reaches down over the bottom safe area, so that comes off.
    private func updatePeek() {
        let half = map.screenHeight / 2
        guard half > 0, headerBottom > 0 else { return }
        let peek = min((navigationInset + headerBottom + Self.peekMargin - windowBottomInset).rounded(), half - 24)
        if sheets.measuredPeek[route] != peek { sheets.measuredPeek[route] = peek }
    }

    private var windowBottomInset: CGFloat {
        UIApplication.shared.connectedScenes.compactMap { ($0 as? UIWindowScene)?.keyWindow }.first?.safeAreaInsets.bottom ?? 0
    }

    private var loadingSkeleton: some View {
        VStack(alignment: .leading, spacing: 12) {
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .fill(Color(.secondarySystemFill))
                .frame(height: 192)
            Group {
                Text(String(repeating: "Placeholder text line ", count: 9)).lineLimit(3)
                Text(String(repeating: "Placeholder ", count: 7)).font(.subheadline).lineLimit(2)
            }
            .padding(.horizontal, Self.inset)
        }
        .redacted(reason: .placeholder)
        .shimmering()
        .accessibilityHidden(true)
    }

    @ViewBuilder
    private var unavailable: some View {
        if failure == .offline {
            ContentUnavailableView {
                Label("offline.emptyState.title", systemImage: "wifi.slash")
            } description: {
                Text("offline.emptyState.description")
            } actions: {
                Button("offline.retry", action: onRetry).buttonStyle(.bordered)
            }
        } else {
            ContentUnavailableView("place.unavailable.title", systemImage: "mappin.slash",
                                   description: Text("place.unavailable.description"))
        }
    }

    @ViewBuilder
    private var copyBanner: some View {
        if let copied {
            Label(copied, systemImage: "checkmark.circle.fill")
                .font(.subheadline.weight(.medium))
                .padding(.horizontal, 16)
                .padding(.vertical, 10)
                .glassEffect(.regular, in: Capsule())
                .padding(.bottom, 24)
                .transition(.move(edge: .bottom).combined(with: .opacity))
        }
    }
}
