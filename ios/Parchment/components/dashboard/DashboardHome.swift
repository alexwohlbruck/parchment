import SwiftUI

struct DashboardHome: View {
    @Environment(WindowScope.self) private var scope
    @Environment(SheetZoom.self) private var zoom
    var isCollapsed: Bool
    /// At half height only the library shows; what follows fades in as the sheet rises.
    var isHalf: Bool
    var onSearchFocus: () -> Void
    /// Where the library section ends, measured from the top of the sheet.
    var onLibraryBottom: (CGFloat) -> Void

    @State private var query = ""
    @State private var isSearching = false
    /// Something was opened from the suggestions: search ends once the content sheet has presented, so the row it
    /// zooms out of stays on screen through the zoom.
    @State private var endsSearchOnOpen = false
    @State private var suggestions = SearchSuggestionsModel()
    @FocusState private var searchFocused: Bool
    @Environment(\.dynamicTypeSize) private var dynamicTypeSize
    @Environment(\.isNarrowWindow) private var narrow

    private static let sectionsTop: CGFloat = 12
    private static let sectionSpacing: CGFloat = 24
    /// How many recents show before See all, as Apple Maps.
    private static let recentsPreview = 5
    /// `RECENTS_PAGE_SIZE`, once See all is tapped.
    private static let recentsPage = 10

    @State private var recentsShown = DashboardHome.recentsPreview
    @State private var recentsExpanded = false
    private let recentsStore = RecentsStore.shared

    @Environment(Router.self) private var router
    @Environment(CommandStore.self) private var commands

    private let libraryTiles: [DashboardTile] = [
        DashboardTile(title: "palette.commands.goto.pages.collections", systemImage: "folder", color: .cobalt, route: .library(tab: .collections)),
        DashboardTile(title: "palette.commands.goto.pages.routes", systemImage: "point.topleft.down.to.point.bottomright.curvepath", color: .forest, route: .library(tab: .routes)),
        DashboardTile(title: "palette.commands.goto.pages.layers", systemImage: "square.3.layers.3d", color: .coral, route: .library(tab: .layers)),
        DashboardTile(title: "palette.commands.goto.pages.canvases", systemImage: "map", color: .iris, route: .library(tab: .canvases)),
    ]

    /// Ask sits between Directions and Lookout while it's offered.
    private var navigationTiles: [DashboardTile] {
        [DashboardTile(title: "directions.title", systemImage: "location.north", color: .forest, route: .directions())]
            + (DashboardTileStatus.askOffered ? [DashboardTile(title: "ask.title", systemImage: "bubble.left.and.text.bubble.right", color: .teal, route: DashboardTileStatus.askRoute)] : [])
            + Self.otherNavigationTiles
    }

    private static let otherNavigationTiles: [DashboardTile] = [
        DashboardTile(title: "palette.commands.goto.pages.lookout", systemImage: "binoculars", color: .violet, route: .lookout),
        DashboardTile(title: "timeline.title", systemImage: "clock.arrow.circlepath", color: .amber, route: .timeline()),
        DashboardTile(title: "offlineMaps.title", systemImage: "icloud.and.arrow.down", color: .cobalt, route: .offlineMaps),
        DashboardTile(title: "settings.title", systemImage: "gearshape", color: .parchment, route: .settings),
    ]

    var body: some View {
        VStack(spacing: 0) {
            // Capped as the system search bar is; the field's text still grows to AX2.
            header
                .dynamicTypeSize(...DynamicTypeSize.accessibility2)
                .padding(MobileNavigation.inset)
            if isSearching {
                SearchSuggestionList(model: suggestions, onOpen: endSearchAfterOpening)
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
        .onChange(of: isSearching, initial: true) { _, searching in commands.isSearchActive = searching }
        .onChange(of: commands.searchFocusRequest) { searchFocused = true }
        .onChange(of: commands.searchEscapeRequest) {
            if query.isEmpty { endSearch() } else { query = "" }
        }
        .onChange(of: isCollapsed) { _, collapsed in
            if collapsed && !endsSearchOnOpen { endSearch() }
        }

        .onAppear(perform: launchSearch)
    }

    private var home: some View {
        List {
            VStack(alignment: .leading, spacing: 8) {
                section("library.title", tiles: libraryTiles)
                FrequentPlacesRow(inset: MobileNavigation.inset).padding(.horizontal, -MobileNavigation.inset)
            }
            .onGeometryChange(for: CGFloat.self) { $0.size.height } action: { height in
                onLibraryBottom(MobileNavigation.peekHeight + Self.sectionsTop + height)
            }
            .opacity(isCollapsed ? 0 : 1)
            .dashboardRow(top: Self.sectionsTop)
            section("navigation.title", tiles: navigationTiles)
                .opacity(isCollapsed || isHalf ? 0 : 1)
                .dashboardRow(top: Self.sectionSpacing)
            recents
        }
        .listStyle(.plain)
        .scrollContentBackground(.hidden)
        .environment(\.defaultMinListRowHeight, 0)
        .animation(.easeOut(duration: 0.2), value: isCollapsed)
        .animation(.easeOut(duration: 0.2), value: isHalf)
        .scrollBounceBehavior(.basedOnSize)
        .scrollDisabled(isCollapsed)
        .task { await recentsStore.hydrate() }
        .task(id: AuthStore.shared.me?.id) {
            if AuthStore.shared.me == nil { AskStore.shared.access = nil } else { await AskService.shared.loadAccess(fresh: true) }
        }
    }

    private func endSearchAfterOpening() {
        if router.isContentOpen { return endSearch() }
        endsSearchOnOpen = true
        zoom.afterPresenting {
            endsSearchOnOpen = false
            endSearch()
        }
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
        HStack(spacing: narrow ? 4 : 10) {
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
                    .help(Text("general.clearSearch"))
                } else if !isSearching, HotkeyService.isEnabled(.palette) {
                    PaletteButton()
                }
            }
            .padding(.leading, 16)
            .padding(.trailing, 12)
            .padding(.vertical, 2)
            .frame(minHeight: MobileNavigation.searchHeight)
            .frame(minWidth: CompactWidth.searchFieldMinimum)
            .background(.fill.tertiary, in: .capsule)
            .contentShape(.capsule)
            .onTapGesture { searchFocused = true }
            .onGeometryChange(for: CGFloat.self) { $0.size.height } action: { DashboardPeekDetent.searchHeight = $0 }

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
                // At 280 wide the field keeps its 160 beside both only with the smallest targets and gaps.
                SyncStatusChip(height: narrow ? 44 : MobileNavigation.searchHeight)
                AccountMenu(size: narrow ? 44 : MobileNavigation.searchHeight)
            }
        }
    }

    @State private var tileSlots: [AppRoute: CGFloat] = [:]
    @State private var tileTitles: [AppRoute: CGFloat] = [:]

    /// Tiles whose title would be cut at the regular size.
    private var overflowingTiles: [AppRoute] {
        dynamicTypeSize.isAccessibilitySize ? [] : tileTitles.compactMap { route, title in
            tileSlots[route].flatMap { title > $0 + 0.5 ? route : nil }
        }
    }

    private var tileColumns: Int { CompactWidth.tileColumns(narrow: narrow, accessibilitySize: dynamicTypeSize.isAccessibilitySize) }

    private func section(_ title: LocalizedStringKey, tiles: [DashboardTile]) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            SectionHeader(title: title)
            LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 8), count: tileColumns), spacing: 8) {
                ForEach(tiles) { tile in
                    let status = DashboardTileStatus.status(for: tile.route)
                    Button { router.push(tile.route) } label: {
                        HStack(spacing: 12) {
                            ItemIcon(systemImage: tile.systemImage, color: tile.color)
                                .overlay(alignment: .topTrailing) {
                                    if let status { TileStatusBadge(status: status, tint: tile.color.ghost.foreground).offset(x: 5, y: -5) }
                                }
                            VStack(alignment: .leading, spacing: 1) {
                                // Every tile steps down together when any title would not fit, so the grid keeps one size.
                                Text(tile.title)
                                    .font((overflowingTiles.isEmpty ? Font.subheadline : .footnote).weight(.medium))
                                    .foregroundStyle(.primary)
                                    .lineLimit(dynamicTypeSize.isAccessibilitySize ? nil : 1)
                                    .frame(maxWidth: .infinity, alignment: .leading)
                                    .onGeometryChange(for: CGFloat.self) { $0.size.width } action: { tileSlots[tile.route] = $0 }
                                    .background(alignment: .leading) {
                                        Text(tile.title).font(.subheadline.weight(.medium)).fixedSize().hidden()
                                            .onGeometryChange(for: CGFloat.self) { $0.size.width } action: { tileTitles[tile.route] = $0 }
                                    }
                                if let status {
                                    Text(verbatim: DashboardTileStatus.text(status))
                                        .font(.caption)
                                        .foregroundStyle(status.error ? AnyShapeStyle(.red) : AnyShapeStyle(.secondary))
                                        .lineLimit(dynamicTypeSize.isAccessibilitySize ? nil : 1)
                                        .contentTransition(.numericText())
                                }
                            }
                            Spacer(minLength: 0)
                        }
                        .padding(12)
                        .overlay(alignment: .bottom) {
                            if let percent = status?.percent, status?.indicator == .progress {
                                ProgressView(value: Double(percent), total: 100)
                                    .tint(tile.color.ghost.foreground)
                                    .padding(.horizontal, 16)
                                    .padding(.bottom, 5)
                            }
                        }
                        .background(.fill.quaternary, in: .rect(cornerRadius: 16, style: .continuous))
                        .contentShape(.rect(cornerRadius: 16, style: .continuous))
                    }
                    .buttonStyle(.plain)
                    .accessibilityElement(children: .ignore)
                    .accessibilityLabel(Text(tile.title))
                    .accessibilityValue(status.map(DashboardTileStatus.text) ?? "")
                    .accessibilityAddTraits(.isButton)
                    .animation(.default, value: status)
                    .hoverEffect(.highlight)
                    .contentShape(.hoverEffect, .rect(cornerRadius: 16, style: .continuous))
                }
            }
        }
    }

    /// Hidden when there are none, as on the web. The first five in a card, all of them ten at a time after See all.
    @ViewBuilder
    private var recents: some View {
        let items = RecentItem.merged(searches: recentsStore.searches.entries, places: recentsStore.places.entries)
        if !items.isEmpty {
            let shown = Array(items.prefix(recentsShown))
            Group {
                HStack(alignment: .firstTextBaseline) {
                    SectionHeader(title: "general.recents")
                    if !recentsExpanded, items.count > shown.count {
                        Button("general.seeAll") {
                            recentsExpanded = true
                            recentsShown = Self.recentsPage
                        }
                        .font(.subheadline)
                        .buttonStyle(.borderless)
                    }
                }
                .padding(.bottom, 8)
                .dashboardRow(top: Self.sectionSpacing)
                ForEach(Array(shown.enumerated()), id: \.element.id) { index, item in
                    RecentRow(item: item, onOpen: {
                        zoom.sourceID = RecentRow.zoomID(item)
                        RecentOpener.open(item, in: scope)
                    }, onRemove: {
                        withAnimation { recentsStore.forget(item.identity) }
                    })
                        .padding(.horizontal, Self.cardPadding)
                        .padding(.vertical, 11)
                        .overlay(alignment: .bottom) {
                            if index < shown.count - 1 { Divider().padding(.leading, Self.cardPadding + ItemIcon.Size.sm.tile + 12) }
                        }
                        .listRowInsets(EdgeInsets(top: 0, leading: MobileNavigation.inset, bottom: 0, trailing: MobileNavigation.inset))
                        .listRowSeparator(.hidden)
                        .listRowBackground(cardSegment(first: index == 0, last: index == shown.count - 1).opacity(isCollapsed || isHalf ? 0 : 1))
                        .onAppear {
                            if recentsExpanded, item.id == shown.last?.id, recentsShown < items.count { recentsShown += Self.recentsPage }
                        }
                }
            }
            .opacity(isCollapsed || isHalf ? 0 : 1)
            .onChange(of: isHalf) { _, half in
                guard half else { return }
                recentsExpanded = false
                recentsShown = Self.recentsPreview
            }
        }
    }

    private static let cardPadding: CGFloat = 12
    private static let cardRadius: CGFloat = 16

    /// One row's slice of the inset card, so the rows stay list rows that swipe.
    private func cardSegment(first: Bool, last: Bool) -> some View {
        let top = first ? Self.cardRadius : 0
        let bottom = last ? Self.cardRadius : 0
        return UnevenRoundedRectangle(topLeadingRadius: top, bottomLeadingRadius: bottom, bottomTrailingRadius: bottom,
                                      topTrailingRadius: top, style: .continuous)
            .fill(.fill.quaternary)
            .padding(.horizontal, MobileNavigation.inset)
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
