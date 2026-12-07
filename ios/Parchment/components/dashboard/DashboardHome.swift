import SwiftUI

struct DashboardHome: View {
    var isCollapsed: Bool
    /// At half height only the library shows; what follows fades in as the sheet rises.
    var isHalf: Bool
    var onSearchFocus: () -> Void
    /// Where the library section ends, measured from the top of the sheet.
    var onLibraryBottom: (CGFloat) -> Void

    @State private var query = ""
    @State private var isSearching = false
    @State private var suggestions = SearchSuggestionsModel()
    @FocusState private var searchFocused: Bool

    private static let sectionsTop: CGFloat = 12
    /// `RECENTS_PAGE_SIZE`.
    private static let recentsPage = 10

    @State private var recentsShown = DashboardHome.recentsPage
    private let recentsStore = RecentsStore.shared

    private let router = Router.shared

    private let libraryTiles: [DashboardTile] = [
        DashboardTile(title: "palette.commands.goto.pages.collections", systemImage: "folder", color: .cobalt, route: .library(tab: .collections)),
        DashboardTile(title: "palette.commands.goto.pages.routes", systemImage: "point.topleft.down.to.point.bottomright.curvepath", color: .forest, route: .library(tab: .routes)),
        DashboardTile(title: "palette.commands.goto.pages.layers", systemImage: "square.3.layers.3d", color: .coral, route: .library(tab: .layers)),
        DashboardTile(title: "palette.commands.goto.pages.canvases", systemImage: "map", color: .iris, route: .library(tab: .canvases)),
    ]

    /// Ask joins these once its feature can check the user's access.
    private let navigationTiles: [DashboardTile] = [
        DashboardTile(title: "directions.title", systemImage: "location.north", color: .forest, route: .directions),
        DashboardTile(title: "palette.commands.goto.pages.lookout", systemImage: "binoculars", color: .violet, route: .lookout),
        DashboardTile(title: "timeline.title", systemImage: "clock.arrow.circlepath", color: .amber, route: .timeline),
        DashboardTile(title: "offlineMaps.title", systemImage: "icloud.and.arrow.down", color: .cobalt, route: .offlineMaps),
        DashboardTile(title: "settings.title", systemImage: "gearshape", color: .parchment, route: .settings),
    ]

    var body: some View {
        VStack(spacing: 0) {
            header
                .padding(MobileNavigation.inset)
            if isSearching {
                SearchSuggestionList(model: suggestions, onOpen: endSearch)
            } else {
                home
            }
        }
        .ignoresSafeArea(edges: .bottom)
        .onChange(of: searchFocused) { _, focused in
            guard focused else { return }
            isSearching = true
            onSearchFocus()
        }
        .onChange(of: query) { _, query in suggestions.update(query) }
        .onChange(of: isCollapsed) { _, collapsed in
            if collapsed { endSearch() }
        }
        .onAppear(perform: launchSearch)
    }

    private var home: some View {
        List {
            VStack(alignment: .leading, spacing: 8) {
                section("library.title", tiles: libraryTiles)
                FrequentPlacesRow().padding(.horizontal, -MobileNavigation.inset)
            }
            .onGeometryChange(for: CGFloat.self) { $0.size.height } action: { height in
                onLibraryBottom(MobileNavigation.peekHeight + Self.sectionsTop + height)
            }
            .opacity(isCollapsed ? 0 : 1)
            .dashboardRow(top: Self.sectionsTop)
            section("navigation.title", tiles: navigationTiles)
                .opacity(isCollapsed || isHalf ? 0 : 1)
                .dashboardRow(top: 24)
            recents
        }
        .listStyle(.plain)
        .scrollContentBackground(.hidden)
        .environment(\.defaultMinListRowHeight, 44)
        .animation(.easeOut(duration: 0.2), value: isCollapsed)
        .animation(.easeOut(duration: 0.2), value: isHalf)
        .scrollBounceBehavior(.basedOnSize)
        .scrollDisabled(isCollapsed)
        .task { await recentsStore.hydrate() }
    }

    /// Leaving search clears the query and brings the dashboard back.
    private func endSearch() {
        query = ""
        searchFocused = false
        isSearching = false
        suggestions.update("")
    }

    /// The keyboard's Search commits the query as typed; an empty one does nothing.
    private func commit() {
        guard !query.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { return }
        let route = SearchResults.route(query: query)
        endSearch()
        router.push(route)
    }

    private func launchSearch() {
        #if DEBUG
        guard let text = LaunchOptions.search else { return }
        isSearching = true
        onSearchFocus()
        query = text
        searchFocused = true
        #endif
    }

    private var header: some View {
        HStack(spacing: 10) {
            HStack(spacing: 8) {
                Image(systemName: "magnifyingglass")
                    .foregroundStyle(.secondary)
                TextField("palette.placeholder.default", text: $query)
                    .focused($searchFocused)
                    .submitLabel(.search)
                    .autocorrectionDisabled()
                    .onSubmit(commit)
                if !query.isEmpty {
                    Button { query = "" } label: {
                        Image(systemName: "xmark.circle.fill").foregroundStyle(.secondary)
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(Text("general.clearSearch"))
                }
            }
            .padding(.leading, 16)
            .padding(.trailing, 12)
            .frame(height: MobileNavigation.searchHeight)
            .background(.fill.tertiary, in: .capsule)

            if isSearching {
                Button(action: endSearch) {
                    Image(systemName: "xmark")
                        .font(.body.weight(.semibold))
                        .frame(width: MobileNavigation.searchHeight, height: MobileNavigation.searchHeight)
                        .glassEffect(.regular.interactive(), in: .circle)
                }
                .buttonStyle(.plain)
                .accessibilityLabel(Text("general.close"))
            } else {
                RecoveryWordsHint(size: MobileNavigation.searchHeight)
                AccountMenu(size: MobileNavigation.searchHeight)
            }
        }
    }

    private func section(_ title: LocalizedStringKey, tiles: [DashboardTile]) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            SectionHeader(title: title)
            LazyVGrid(columns: [GridItem(.flexible(), spacing: 8), GridItem(.flexible(), spacing: 8)], spacing: 8) {
                ForEach(tiles) { tile in
                    Button { router.push(tile.route) } label: {
                        HStack(spacing: 12) {
                            ItemIcon(systemImage: tile.systemImage, color: tile.color)
                            Text(tile.title)
                                .font(.subheadline.weight(.medium))
                                .foregroundStyle(.primary)
                            Spacer(minLength: 0)
                        }
                        .padding(12)
                        .background(.fill.quaternary, in: .rect(cornerRadius: 16, style: .continuous))
                        .contentShape(.rect(cornerRadius: 16, style: .continuous))
                    }
                    .buttonStyle(.plain)
                }
            }
        }
    }

    /// Hidden when there are none, as on the web. Ten at a time, the next ten as the list nears its end.
    @ViewBuilder
    private var recents: some View {
        let items = RecentItem.merged(searches: recentsStore.searches.entries, places: recentsStore.places.entries)
        if !items.isEmpty {
            Section {
                ForEach(items.prefix(recentsShown)) { item in
                    RecentRow(item: item, onOpen: { RecentOpener.open(item) }, onRemove: { recentsStore.forget(item.identity) })
                        .listRowInsets(EdgeInsets(top: 0, leading: MobileNavigation.inset, bottom: 0, trailing: MobileNavigation.inset))
                        .listRowBackground(Color.clear)
                        .onAppear {
                            if item.id == items.prefix(recentsShown).last?.id, recentsShown < items.count { recentsShown += Self.recentsPage }
                        }
                }
            } header: {
                SectionHeader(title: "general.recents")
                    .padding(.top, 16)
            }
            .opacity(isCollapsed || isHalf ? 0 : 1)
            .listSectionSeparator(.hidden)
        }
    }
}

private extension View {
    /// A dashboard block as a list row: no separator, no background, the sheet's inset.
    func dashboardRow(top: CGFloat) -> some View {
        listRowInsets(EdgeInsets(top: top, leading: MobileNavigation.inset, bottom: 0, trailing: MobileNavigation.inset))
            .listRowSeparator(.hidden)
            .listRowBackground(Color.clear)
    }
}

private struct DashboardTile: Identifiable {
    let title: LocalizedStringKey
    let systemImage: String
    let color: ThemeColor
    let route: AppRoute

    var id: AppRoute { route }
}
