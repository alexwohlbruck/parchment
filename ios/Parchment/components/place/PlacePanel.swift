import ParchmentKit
import SwiftUI

/// Everything in the place view outside the tabs 10b adds, as `PlacePanel.vue`.
struct PlacePanel: View {
    let place: Place?
    let loading: Bool
    let failure: PlaceStore.Failure?
    /// Only device data shows, from a saved area or a local seed (21c).
    var shownOffline = false
    let route: AppRoute
    /// Stands in for the place's header, actions and pinned title, as `PlacePanel.vue`'s slots (My location).
    var slots: PlacePanelSlots?
    let onRetry: () -> Void

    @State private var isAddressExpanded = Self.launchExpanded("address")
    @State private var isHoursExpanded = Self.launchExpanded("hours")
    @State private var copied: String?
    @State private var copyCount = 0
    @State private var browser: BrowserPage?
    @State private var navigationInset: CGFloat = 0
    @State private var headerBottom: CGFloat = 0
    @State private var widgets = PlaceWidgetsModel()
    /// A `?tab=` deep link, which pushes that related list once it loads.
    @State private var pendingTab: String?
    @State private var tab: PlaceTab
    @State private var stopBoard: StopBoardModel?
    @State private var backgroundedAt: Date?
    @Environment(\.scenePhase) private var scenePhase

    init(place: Place?, loading: Bool, failure: PlaceStore.Failure?, shownOffline: Bool = false, route: AppRoute,
         slots: PlacePanelSlots? = nil, onRetry: @escaping () -> Void) {
        self.place = place
        self.loading = loading
        self.failure = failure
        self.shownOffline = shownOffline
        self.route = route
        self.slots = slots
        self.onRetry = onRetry
        let tab = route.placeQuery?.tab
        _pendingTab = State(initialValue: tab)
        _tab = State(initialValue: tab.flatMap(PlaceTab.init(rawValue:)) ?? .overview)
    }

    private let sheets = SheetStore.shared
    private let map = MapStore.shared

    private static let inset: CGFloat = 16
    /// Between the actions, at a glance, photos, Details and sources.
    static let blockSpacing: CGFloat = 24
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
        .navigationTitle(slots?.title ?? place.map(PlaceHeader.title) ?? "")
        .toolbar(place == nil ? .automatic : .hidden, for: .navigationBar)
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
            LazyVStack(alignment: .leading, spacing: Self.blockSpacing) {
                VStack(alignment: .leading, spacing: 0) {
                    if shownOffline { OfflineDataNotice(text: "offlineMaps.notice.place").padding(.bottom, 12) }
                    if let slots {
                        slots.header
                        slots.actions.padding(.top, 16)
                    } else {
                        PlaceHeader(place: place)
                        if let stopBoard { stationLines(stopBoard).padding(.top, 8) }
                        PlaceActions(place: place, route: route).padding(.top, 16)
                    }
                }
                .padding(.horizontal, Self.inset)
                .onGeometryChange(for: CGFloat.self) { $0.frame(in: .named(Self.space)).maxY } action: { bottom in
                    headerBottom = bottom
                    updatePeek()
                }
                let tabs = tabs(place)
                if tabs.count > 1 {
                    Picker("place.tabs.overview", selection: $tab.animation(.smooth)) {
                        ForEach(tabs, id: \.self) { Text($0.title).tag($0) }
                    }
                    .pickerStyle(.segmented)
                    .labelsHidden()
                    .padding(.horizontal, Self.inset)
                }
                let shown = tabs.contains(tab) ? tab : .overview
                Group {
                    switch shown {
                    case .overview:
                        PlaceGlance(place: place).padding(.horizontal, Self.inset)
                        if loading {
                            loadingSkeleton
                        } else {
                            PlaceGallery(place: place)
                            overview(place).padding(.horizontal, Self.inset)
                        }
                    case .departures:
                        if let stopBoard { StopDeparturesTab(board: stopBoard).padding(.horizontal, Self.inset) }
                    case .reviews:
                        ReviewsSection(place: place) { await PlaceService.shared.refresh(route) }.padding(.horizontal, Self.inset)
                    case .about:
                        OsmTagsWidget(tags: osmTags).padding(.horizontal, Self.inset)
                    }
                }
                .transition(.opacity)
                if !loading { PlaceSources(place: place).padding(.horizontal, Self.inset) }
                if PlaceListings.isAvailable(for: place) {
                    PlaceListings(place: place) { await PlaceService.shared.refresh(route) }.padding(.horizontal, Self.inset)
                }
            }
            .padding(.bottom, Self.inset)
            .coordinateSpace(.named(Self.space))
        }
        // The name stays at the top as the card scrolls under it, behind the system's scroll edge.
        .safeAreaBar(edge: .top) {
            PlaceTitleRow(title: slots?.title ?? PlaceHeader.title(place))
                .padding(.horizontal, Self.inset)
                .padding(.top, 12)
                .padding(.bottom, 4)
        }
        .scrollEdgeEffectStyle(.hard, for: .top)
        // Text over the map's colours needs the opaque sheet surface, not the translucent default.
        .presentationBackground(Color(.systemBackground))
        .onChange(of: relatedGroups(place), initial: true) { _, groups in
            for entry in groups { RelatedPlacesStore.shared.set(entry.group, place: route, tab: entry.tab) }
            guard let tab = pendingTab, groups.contains(where: { $0.tab == tab }) else { return }
            pendingTab = nil
            openRelated(tab)
        }
        .onChange(of: tab) { _, tab in
            Router.shared.setQuery(PlaceQuery(tab: tab == .overview ? nil : tab.rawValue, complex: query.complex), for: route)
        }
        .onGeometryChange(for: CGFloat.self) { $0.safeAreaInsets.top } action: {
            navigationInset = $0
            updatePeek()
        }
        .task(id: PlaceWidgetsModel.Request(placeId: place.id, descriptors: place.widgets, complex: query.complex)) {
            await widgets.load(PlaceWidgetsModel.Request(placeId: place.id, descriptors: place.widgets, complex: query.complex))
        }
        .task(id: PlaceVisitsSummary.request(for: place)) { await PlaceVisitsSummary.load(for: place) }
        .onChange(of: transitWidget?.info, initial: true) { _, _ in updateStopBoard() }
        .task(id: stopBoard?.alertQuery?.key) { await stopBoard?.loadAlerts() }
        .task(id: stopBoard?.info.point) { await PortolanStore.shared.ensureStopIndex(at: stopBoard?.info.point) }
        .onChange(of: scenePhase) { _, phase in refreshBoardOnReturn(phase) }
        .onChange(of: stopBoard?.stopService(.now), initial: true) { _, service in StopServiceStore.shared.publish(.place(place.id), service) }
        .onAppear { StopServiceStore.shared.publish(.place(place.id), stopBoard?.stopService(.now)) }
        .onDisappear { StopServiceStore.shared.publish(.place(place.id), nil) }
    }

    // MARK: Overview

    /// Everything below the photos, stacked as Maps lays a place card out; each related group opens its full list.
    private func overview(_ place: Place) -> some View {
        VStack(alignment: .leading, spacing: Self.blockSpacing) {
            UnmappedPlaceCard(place: place)
            PlaceBooking(place: place, spacing: Self.blockSpacing) {
                DetailsList(place: place, isAddressExpanded: $isAddressExpanded, isHoursExpanded: $isHoursExpanded)
            }
            PlaceVisitsSummary(place: place, route: route)
            PlaceWidgets(place: place, widgets: overviewWidgets, onSelectTab: openRelated, stopBoard: stopBoard) {
                withAnimation(.smooth) { tab = .departures }
            }
            PlaceCollections(place: place)
            BrandSeeAllChip(place: place)
            NearbyCategories(place: place)
        }
    }

    /// Overview always; Reviews when the place has some; About when the OpenStreetMap details have rows.
    private func tabs(_ place: Place) -> [PlaceTab] {
        var tabs: [PlaceTab] = [.overview]
        if stopBoard != nil { tabs.append(.departures) }
        if !place.reviews.isEmpty || MangroveReviewModel.canReview(place) { tabs.append(.reviews) }
        if OsmTagsWidget.hasRows(osmTags) { tabs.append(.about) }
        return tabs
    }

    private var osmTags: [PlaceWidgetsModel.OsmTag] {
        widgets.widgets.lazy.compactMap { widget -> [PlaceWidgetsModel.OsmTag]? in
            if case .loaded(.osmTags(let tags)) = widget.state { tags } else { nil }
        }.first ?? []
    }

    private var overviewWidgets: [PlaceWidgetsModel.Widget] {
        widgets.widgets.filter { widget in
            if case .loaded(.osmTags) = widget.state { false } else { true }
        }
    }

    // MARK: Departures

    /// The transit widget's board, with the params it was fetched with.
    private var transitWidget: (info: TransitStopInfo, params: [String: String])? {
        widgets.widgets.lazy.compactMap { widget -> (TransitStopInfo, [String: String])? in
            guard case .loaded(.transit(let info)) = widget.state else { return nil }
            return (info, widget.descriptor.query.merging(query.complex ? ["complex": "1"] : [:]) { $1 })
        }.first
    }

    /// A board shows once the stop is known or has runs, as `hasTransitData`.
    private func updateStopBoard() {
        guard let (info, params) = transitWidget, info.onestopId != nil || info.stopId != nil || !info.departures.isEmpty else {
            stopBoard = nil
            return
        }
        if let stopBoard { stopBoard.update(info) } else { stopBoard = StopBoardModel(info: info, params: params) }
    }

    private func stationLines(_ board: StopBoardModel) -> some View {
        SwiftUI.TimelineView(.everyMinute) { context in
            let lines = board.stationLines(context.date)
            if !lines.isEmpty { StationLineBullets(lines: lines, at: board.info.point, feedId: board.info.feedId) }
        }
    }

    /// The web never refreshes an open board; the app does once it has been away a minute.
    private func refreshBoardOnReturn(_ phase: ScenePhase) {
        switch phase {
        case .background: backgroundedAt = .now
        case .active:
            if let away = backgroundedAt, Date.now.timeIntervalSince(away) > 60, stopBoard != nil {
                Task { await widgets.refresh(.transit) }
            }
            backgroundedAt = nil
        default: break
        }
    }

    private func relatedGroups(_ place: Place) -> [RelatedGroupEntry] {
        widgets.widgets.compactMap { widget in
            guard case .loaded(.related(let data)) = widget.state, let tab = RelatedPlacesInfo.tabId(widget) else { return nil }
            let info = RelatedPlacesInfo(data: data, placeName: place.name?.value.nilIfEmpty)
            guard info.hasResults else { return nil }
            return RelatedGroupEntry(tab: tab, group: .init(data: data, params: widget.descriptor.query, heading: info.heading))
        }
    }

    private func openRelated(_ tab: String) {
        Router.shared.push(.placeRelated(of: route, tab: tab))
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
                Text.skeleton(words: 27).lineLimit(3)
                Text.skeleton(words: 7).font(.subheadline).lineLimit(2)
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
            Label { Text(copied) } icon: {
                Image(systemName: "checkmark.circle.fill").symbolEffect(.bounce, value: copyCount)
            }
                .font(.subheadline.weight(.medium))
                .padding(.horizontal, 16)
                .padding(.vertical, 10)
                .glassEffect(.regular, in: Capsule())
                .padding(.bottom, 24)
                .transition(.move(edge: .bottom).combined(with: .opacity))
        }
    }
}

/// The segments under the actions, as the web's place tabs; related groups push their own list instead.
enum PlaceTab: String {
    case overview, departures = "transit", reviews, about

    var title: LocalizedStringKey {
        switch self {
        case .overview: "place.tabs.overview"
        case .departures: "place.transit.departures"
        case .reviews: "place.tabs.reviews"
        case .about: "place.tabs.about"
        }
    }
}

private struct RelatedGroupEntry: Equatable {
    var tab: String
    var group: RelatedPlacesStore.Group
}

/// What a page built on the place panel shows in place of the place's own header and actions.
struct PlacePanelSlots {
    var title: String
    var header: AnyView
    var actions: AnyView
}
