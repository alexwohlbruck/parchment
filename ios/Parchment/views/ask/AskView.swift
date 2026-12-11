import ParchmentKit
import SwiftUI

/// `Ask.vue`: the locked states, Home with its composer, or the conversation, with the cited places and the
/// travel-time area on the map.
struct AskView: View {
    @Environment(DirectionsStore.self) private var directions
    @Environment(Router.self) private var router
    @Environment(SheetStore.self) private var sheets
    @Environment(WindowScope.self) private var scope
    let route: AppRoute

    @State private var draft = ""
    @State private var browsing: BrowsedPage?
    @FocusState private var composerFocused: Bool

    private let store = AskStore.shared
    private let service = AskService.shared
    @Environment(MapStore.self) private var map
    @Environment(SearchStore.self) private var search

    private var query: AskQuery {
        if case .ask(let query) = route { query } else { AskQuery() }
    }

    var body: some View {
        content
            .navigationTitle("ask.title")
            .toolbar { SheetCloseRoom() }
            .sheet(item: $browsing) { SafariView(url: $0.url).ignoresSafeArea() }
            .task(id: query) { await start() }
            .onAppear(perform: showOnMap)
            .onDisappear(perform: leave)
            .onChange(of: store.mapPlaces) { _, _ in showOnMap() }
            .onChange(of: store.current?.reach) { _, _ in frame() }
            .onChange(of: composerFocused) { _, focused in
                if focused { sheets.requestContentDetent(.fraction(1)) }
            }
    }

    /// Sending drops the keyboard and the sheet to half, so the map can show what the answer finds.
    private func lowerAfterSending() {
        composerFocused = false
        sheets.requestContentDetent(.fraction(0.5))
    }

    @ViewBuilder private var content: some View {
        switch store.access {
        case nil:
            ProgressView().frame(maxWidth: .infinity, maxHeight: .infinity)
        case .notConfigured:
            ContentUnavailableView("ask.notConfigured", systemImage: "questionmark.bubble")
        case .turnedOff:
            ContentUnavailableView {
                Label("ask.off.title", systemImage: "power")
            } actions: {
                Button("ask.off.action") { router.push(.askSettings()) }.buttonStyle(.bordered)
            }
        case .quotaExceeded(_, let resetsAt):
            locked(title: "ask.quota.title", description: t("ask.quota.description", ["date": AskText.resetDay(resetsAt)]))
        case .notPermitted:
            locked(title: nil, description: t("ask.locked.description"))
        case .own, .system:
            if hasSubject && query.question == nil && store.exchanges.isEmpty { subject }
            else if store.exchanges.isEmpty && query.question == nil && query.thread == nil { home } else { conversation }
        }
    }

    private func locked(title: LocalizedStringKey?, description: String) -> some View {
        ContentUnavailableView {
            Label {
                if let title { Text(title) }
            } icon: {
                Image(systemName: "questionmark.bubble")
            }
        } description: {
            Text(verbatim: description)
        } actions: {
            VStack(spacing: 8) {
                if OpenRouterConnectService.isOffered(server: ServerStore.shared.selected) {
                    Button("ask.connect.action") { router.push(.connectOpenrouter) }.buttonStyle(.borderedProminent)
                }
                Button("ask.locked.addKey") { router.push(.integrations(focus: "openrouter")) }.buttonStyle(.bordered)
            }
        }
    }

    private var home: some View {
        AskThreadList()
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .task {
                service.cancel()
                store.reset()
                await AskHistoryStore.shared.load()
            }
            .safeAreaInset(edge: .bottom, spacing: 0) {
                AskComposer(text: $draft, placeholder: "ask.placeholder", isRunning: false, focused: $composerFocused, send: {
                    let question = draft.trimmingCharacters(in: .whitespacesAndNewlines)
                    draft = ""
                    router.push(.ask(AskQuery(question: question)))
                }, stop: {})
            }
    }

    /// Asking about a place or a spot (19b): its heading, then the composer, focused. The first question carries it.
    private var hasSubject: Bool { query.placeId != nil || point != nil }

    private var subject: some View {
        VStack(alignment: .leading) {
            if let name = query.placeName ?? point?.name {
                Text(verbatim: t("ask.aboutPlace.title", ["name": name]))
                    .font(.title3.bold())
                    .padding(.horizontal, 16)
                    .padding(.top, 8)
            }
            Spacer()
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .safeAreaInset(edge: .bottom, spacing: 0) {
            AskComposer(text: $draft, placeholder: "ask.aboutPlace.placeholder", isRunning: false, focused: $composerFocused, send: {
                let question = draft.trimmingCharacters(in: .whitespacesAndNewlines)
                draft = ""
                lowerAfterSending()
                service.ask(question, placeId: query.placeId, point: point)
            }, stop: {})
        }
        .onAppear { composerFocused = true }
    }

    private var conversation: some View {
        ScrollViewReader { proxy in
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 24) {
                    ForEach(store.exchanges) { exchange in
                        AskExchangeView(exchange: exchange, isLatest: exchange.id == store.current?.id, actions: actions)
                            .id(exchange.id)
                    }
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 12)
            }
            .scrollDismissesKeyboard(.interactively)
            .defaultScrollAnchor(.top)
            .onChange(of: store.exchanges.count) { _, _ in
                guard let id = store.current?.id else { return }
                Task {
                    try? await Task.sleep(for: .milliseconds(60))
                    withAnimation(.smooth) { proxy.scrollTo(id, anchor: .top) }
                }
            }
            .safeAreaInset(edge: .bottom, spacing: 0) {
                AskComposer(text: $draft, placeholder: "ask.followUp", isRunning: store.isRunning, focused: $composerFocused,
                            send: { followUp(draft) }, stop: stop)
            }
        }
    }

    private var actions: AskExchangeActions {
        AskExchangeActions(
            retry: { exchange in
                service.ask(exchange.question, followUp: store.exchanges.count > 1, skill: exchange.skill,
                            placeId: exchange.placeId, point: exchange.point)
            },
            followUp: { followUp($0) },
            browse: openBrowse,
            openSource: { browsing = BrowsedPage(url: $0) }
        )
    }

    // MARK: Asking

    /// Asks the route's question as a new conversation, unless it's the one already open.
    private func start() async {
        if hasSubject, query.question == nil {
            service.cancel()
            store.reset()
            await service.loadAccess(fresh: true)
            return
        }
        if store.access?.allowed != true { await service.loadAccess(fresh: true) }
        if let id = query.thread {
            if store.threadId == id {
                if let current = store.current, let trip = current.trip, current.plan == nil { service.replan(trip) }
                return
            }
            await AskHistoryStore.shared.load()
            if let thread = AskHistoryStore.shared.thread(id) {
                service.cancel()
                store.restore(thread)
                if let trip = store.current?.trip { service.replan(trip) }
                return
            }
        }
        guard store.access?.allowed == true, let question = query.question?.trimmingCharacters(in: .whitespacesAndNewlines),
              !question.isEmpty
        else { return }
        if let current = store.exchanges.first, store.exchanges.count >= 1, current.question == question, current.skill == query.skill { return }
        service.ask(question, skill: query.skill, placeId: query.placeId, point: point)
    }

    private var point: AskPoint? {
        guard query.placeId == nil, let lat = query.lat.flatMap(Double.init), let lng = query.lng.flatMap(Double.init) else { return nil }
        return AskPoint(lat: lat, lng: lng, name: query.placeName)
    }

    private func followUp(_ text: String) {
        let question = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !question.isEmpty, !store.isRunning else { return }
        draft = ""
        lowerAfterSending()
        service.ask(question, followUp: true)
    }

    /// Stop: the question comes back to the composer and no answer arrives later.
    private func stop() {
        service.cancel()
        if let question = store.removeRunning() { draft = question }
    }

    private func openBrowse(_ intent: QueryIntent) {
        guard let category = intent.category,
              case .searchResults(var query) = SearchResults.route(categoryId: category.id, categoryName: category.name)
        else { return }
        query.filterParams = FilterQuery.prefixed(QueryIntentFilters.filters(for: intent))
        router.push(.searchResults(query))
    }

    // MARK: Map

    /// The cited places through the search results layer, as search draws them, and the reach under them.
    private func showOnMap() {
        store.enter()
        store.isOnMap = true
        search.begin(route)
        search.setResults(store.mapPlaces)
        search.isCovered = false
        map.onSearchResultTap = { id in
            guard let place = store.mapPlaces.first(where: { $0.id == id }) else { return }
            scope.places.open(place, route: RelatedPlaces.route(place.id))
        }
        frame()
    }

    /// Fits the places' centres and the reach's outer rings, at zoom 16 or wider.
    private func frame() {
        let centers = store.mapPlaces.compactMap { $0.geometry?.value.center }
        let reach = store.current?.reach?.polygons.flatMap { $0.first ?? [] }.compactMap { $0.count > 1 ? Coordinates(lat: $0[1], lng: $0[0]) : nil } ?? []
        map.fit(centers + reach, maxZoom: 16)
    }

    /// Leaving Ask clears the map; a question still running carries on, and the dashboard reports it (30).
    private func leave() {
        store.isOnMap = false
        if search.route == route { search.isCovered = true }
        guard !router.contentStack.contains(where: { if case .ask = $0 { true } else { false } }) else { return }
        store.leave()
        if store.exchanges.contains(where: { $0.trip != nil }), !Self.keepsTrip(router.route) { directions.clearTrip() }
        if !store.isRunning { store.reset() }
        if search.route == route { search.clear() }
        map.onSearchResultTap = nil
    }

    /// Going to Directions or a trip's page keeps Ask's trip on the map.
    private static func keepsTrip(_ route: AppRoute) -> Bool {
        switch route {
        case .directions, .trip: true
        default: false
        }
    }
}

private struct BrowsedPage: Identifiable {
    var url: URL
    var id: String { url.absoluteString }
}
