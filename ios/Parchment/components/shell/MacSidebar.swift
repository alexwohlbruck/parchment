import SwiftUI

/// The Mac window's sidebar (24g), as Maps on Mac: search at the top, then the pages, frequents, the library and
/// recents as a source list. A row opens its page in the panel beside the sidebar.
struct MacSidebar: View {
    @Environment(Router.self) private var router
    @Environment(CommandStore.self) private var commands
    @Environment(WindowScope.self) private var scope
    @State private var query = ""
    /// The open results' search, which the field keeps showing as Maps does.
    @State private var shownQuery: String?
    @State private var suggestions = SearchSuggestionsModel()
    @State private var searchFocused = false

    private let recents = RecentsStore.shared
    private static let recentsShown = 10

    var body: some View {
        Group {
            if !isTyping {
                list
            } else {
                SearchSuggestionList(model: suggestions, onOpen: endSearch)
            }
        }
        // In the column, not a navigation bar drawer: the window owns its toolbar, so the column's bar would sit empty above it.
        .safeAreaBar(edge: .top, spacing: 0) {
            SystemSearchField(text: $query, prompt: String(localized: "general.search"), isFocused: $searchFocused, onSubmit: commit)
                .frame(height: 32)
                .padding(.horizontal, 10)
                .padding(.bottom, 8)
        }
        .onChange(of: query) { _, query in suggestions.update(query) }
        .onChange(of: searchFocused || isTyping, initial: true) { _, searching in commands.isSearchActive = searching }
        .onChange(of: router.contentStack.last, initial: true) { _, route in showQuery(of: route) }
        .onChange(of: commands.searchFocusRequest) { searchFocused = true }
        .onChange(of: commands.searchEscapeRequest) { endSearch() }
        .task { await recents.hydrate() }
        .task(id: AuthStore.shared.me?.id) {
            if AuthStore.shared.me == nil { AskStore.shared.access = nil } else { await AskService.shared.loadAccess(fresh: true) }
        }
    }

    private var list: some View {
        List(selection: selection) {
            Section {
                ForEach(SidebarItem.pages.filter { $0 != .ask || DashboardTileStatus.askOffered }, id: \.self, content: row)
            }
            if BookmarksStore.shared.hasLoaded || !BookmarksStore.shared.frequents.isEmpty {
                Section("dashboard.yourPlaces.title") {
                    FrequentPlacesRow(inSidebar: true)
                }
            }
            Section("library.title") {
                ForEach(SidebarItem.library, id: \.self, content: row)
            }
            recentsSection
        }
        .listStyle(.sidebar)
        // The system's selection, as Finder and Maps draw it, rather than the app's accent.
        .tint(Color.accentColor)
        // Catalyst keeps iOS's 44 pt minimum; Maps' sidebar rows are 32.
        .environment(\.defaultMinListRowHeight, 32)
        .safeAreaBar(edge: .bottom, spacing: 0) { footer }
        .scrollEdgeEffectStyle(.hard, for: .bottom)
    }

    /// Maps' Terms & Conditions link: ours opens About, with the map's data credits.
    private var footer: some View {
        Button { AboutStore.shared.isOpen = true } label: {
            HStack(spacing: 2) {
                Text("about.title")
                Image(systemName: "chevron.forward").imageScale(.small)
            }
            .font(.footnote)
            .foregroundStyle(.secondary)
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.horizontal, 20)
            .padding(.vertical, 12)
            .contentShape(.rect)
        }
        .buttonStyle(.plain)
    }

    private func row(_ item: SidebarItem) -> some View {
        let status = DashboardTileStatus.status(for: item.route)
        return Label(item.title, systemImage: item.systemImage)
            .badge(status.map { Text(verbatim: DashboardTileStatus.text($0)) })
            .tag(item)
            .opensInNewWindow(item.route)
            .accessibilityAction { open(item) }
            .contextMenu { OpenInNewWindowButton(route: item.route) }
    }

    @ViewBuilder
    private var recentsSection: some View {
        let items = RecentItem.merged(searches: recents.searches.entries, places: recents.places.entries)
        if !items.isEmpty {
            Section("general.recents") {
                ForEach(items.prefix(Self.recentsShown)) { item in
                    RecentRow(item: item, inSidebar: true, onOpen: { RecentOpener.open(item, in: scope) },
                              onRemove: { withAnimation { recents.forget(item.identity) } })
                }
                Button("recents.clear") { withAnimation { recents.clearAll() } }
                    .buttonStyle(.borderless)
                    .font(.footnote)
                    .foregroundStyle(.tint)
            }
        }
    }

    /// The row the open page belongs to; choosing one opens its page in place of whatever the panel shows.
    private var selection: Binding<SidebarItem?> {
        Binding(get: { router.contentStack.first.flatMap(SidebarItem.init(route:)) }, set: { item in
            if let item { open(item) }
        })
    }

    private func open(_ item: SidebarItem) {
        router.home()
        router.push(item.route)
    }

    private var isTyping: Bool { !query.isEmpty && query != shownQuery }

    private func commit() {
        guard !query.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { return }
        let route = SearchResults.route(query: query)
        searchFocused = false
        suggestions.update("")
        router.home()
        router.push(route)
    }

    private func showQuery(of route: AppRoute?) {
        if case .searchResults(let search) = route, let text = search.query ?? search.categoryName ?? search.brandName {
            shownQuery = text
            query = text
        } else if let shownQuery {
            if query == shownQuery { query = "" }
            self.shownQuery = nil
        }
    }

    private func endSearch() {
        query = ""
        searchFocused = false
        suggestions.update("")
    }
}

extension SidebarItem {
    var route: AppRoute {
        switch self {
        case .directions: .directions()
        case .ask: DashboardTileStatus.askRoute
        case .lookout: .lookout
        case .timeline: .timeline()
        case .offlineMaps: .offlineMaps
        case .collections: .library(tab: .collections)
        case .routes: .library(tab: .routes)
        case .trips: .library(tab: .trips)
        case .layers: .library(tab: .layers)
        case .canvases: .library(tab: .canvases)
        }
    }

    var title: LocalizedStringKey {
        switch self {
        case .directions: "directions.title"
        case .ask: "ask.title"
        case .lookout: "palette.commands.goto.pages.lookout"
        case .timeline: "timeline.title"
        case .offlineMaps: "offlineMaps.title"
        case .collections: "palette.commands.goto.pages.collections"
        case .routes: "palette.commands.goto.pages.routes"
        case .trips: "palette.commands.goto.pages.trips"
        case .layers: "palette.commands.goto.pages.layers"
        case .canvases: "palette.commands.goto.pages.canvases"
        }
    }

    var systemImage: String {
        switch self {
        case .directions: "arrow.triangle.turn.up.right.diamond"
        case .ask: "bubble.left.and.text.bubble.right"
        case .lookout: "binoculars"
        case .timeline: "clock.arrow.circlepath"
        case .offlineMaps: "icloud.and.arrow.down"
        case .collections: "folder"
        case .routes: "point.topleft.down.to.point.bottomright.curvepath"
        case .trips: "suitcase"
        case .layers: "square.3.layers.3d"
        case .canvases: "map"
        }
    }
}
