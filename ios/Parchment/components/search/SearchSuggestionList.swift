import ParchmentKit
import SwiftUI

/// What the search field suggests, as the palette's Search command lists it: category chips for an empty query, then
/// Browse, Brands, Categories and Places as the user types. A plain list, as Apple Maps' suggestions are.
struct SearchSuggestionList: View {
    @Environment(SheetZoom.self) private var zoom
    @Environment(WindowScope.self) private var scope
    let model: SearchSuggestionsModel
    /// Opening anything ends search.
    var onOpen: () -> Void

    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.locale) private var locale

    private let palette = CategoryPaletteStore.shared
    private let categories = CategoryStore.shared
    @Environment(Router.self) private var router
    private let bookmarks = BookmarksStore.shared
    private let collections = CollectionsStore.shared

    var body: some View {
        Group {
            if model.isLoading {
                ProgressView { Text("palette.commands.search.loading") }
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
            } else if model.isEmpty {
                ContentUnavailableView("palette.commands.search.noResults", systemImage: "magnifyingglass")
            } else {
                list
            }
        }
        .task { await categories.load() }
    }

    private var list: some View {
        List {
            Group {
                if model.showsOfflineNotice {
                    OfflineDataNotice(text: "offlineMaps.notice.search")
                        .listRowInsets(EdgeInsets(top: 8, leading: 16, bottom: 8, trailing: 16))
                        .listRowSeparator(.hidden)
                        .listRowBackground(Color.clear)
                }
                if model.asksFirst { askSection }
                if let browse = model.browse, let title = QueryIntentFilters.browseTitle(for: browse, locale: locale) {
                    Section {
                        row(icon: "ListFilter", category: "default", title: title, subtitle: nil) { openBrowse(browse) }
                    } header: {
                        header("palette.commands.search.groups.browse")
                    }
                }
                ForEach(model.groups, id: \.kind) { group in
                    Section {
                        if group.kind.isChips {
                            chips(group.items)
                                .listRowInsets(EdgeInsets(top: 4, leading: 0, bottom: 8, trailing: 0))
                                .listRowSeparator(.hidden)
                        } else if group.kind == .recents {
                            ForEach(group.items.compactMap(\.recent)) { item in
                                RecentRow(item: item, showsTime: false, badges: recentBadges(item), onOpen: {
                                    zoom.sourceID = RecentRow.zoomID(item)
                                    onOpen()
                                    RecentOpener.open(item, in: scope)
                                }, onRemove: { RecentsStore.shared.forget(item.identity) })
                                .listRowInsets(EdgeInsets(top: 0, leading: 16, bottom: 0, trailing: 16))
                                .alignmentGuide(.listRowSeparatorLeading) { _ in 60 }
                            }
                        } else if group.kind == .frequents {
                            frequentTiles(group.items.compactMap(\.frequent))
                                .listRowInsets(EdgeInsets(top: 4, leading: 0, bottom: 8, trailing: 0))
                                .listRowSeparator(.hidden)
                        } else {
                            ForEach(group.items.compactMap(\.result), id: \.id) { result in resultRow(result) }
                        }
                    } header: {
                        header(LocalizedStringKey(group.kind.headingKey))
                    }
                }
                if !model.asksFirst { askSection }
            }
            .bareRows()
        }
        .listStyle(.plain)
        .listSectionSpacing(.compact)
        .contentMargins(.top, 0, for: .scrollContent)
        .scrollContentBackground(.hidden)
        .scrollDismissesKeyboard(.immediately)
        .environment(\.defaultMinListRowHeight, 44)
    }

    /// Asks the typed question (`groups.ask` first for a question, `groups.askLast` otherwise).
    @ViewBuilder private var askSection: some View {
        if let question = model.askQuery {
            Section {
                row(icon: "MessageCircleQuestion", category: "default", title: question, subtitle: nil) {
                    onOpen()
                    router.push(.ask(AskQuery(question: question)))
                }
            } header: {
                header(model.asksFirst ? "palette.commands.search.groups.ask" : "palette.commands.search.groups.askLast")
            }
        }
    }

    private func header(_ title: LocalizedStringKey) -> some View {
        Text(title)
            .font(.subheadline.weight(.semibold))
            .foregroundStyle(.secondary)
    }

    // MARK: Rows

    private func resultRow(_ result: AutocompleteResult) -> some View {
        if result.type == .bookmark { return AnyView(bookmarkRow(result)) }
        return AnyView(plainRow(result))
    }

    /// A saved place in its own look, with its collections as badges.
    private func bookmarkRow(_ result: AutocompleteResult) -> some View {
        let bookmark = bookmarks.bookmark(result.id)
        let look = bookmark.map { Frequents.chipMeta($0).look }
        return row(icon: look?.icon ?? result.icon ?? "Bookmark", pack: look?.iconPack ?? (result.iconPack == "maki" ? .maki : .lucide),
                   category: "default", title: result.title,
                   subtitle: bookmark.map { $0.frequentType == nil ? $0.address : nil } ?? result.description,
                   themeColor: look?.color, badges: bookmark.map(badges) ?? [], zoomID: "suggestion:\(result.id)") {
            onOpen()
            if let bookmark, let (place, route) = BookmarkSeed.place(bookmark) {
                scope.places.open(place, route: route)
            } else {
                router.push(PlaceRoute.route(for: result.id))
            }
        }
    }

    private func badges(_ bookmark: Bookmark) -> [IconLook] {
        CollectionDisplay.savedPlaceBadges(collectionIds: bookmark.collectionIds, frequentType: bookmark.frequentType, collections: collections.byId)
    }

    private func plainRow(_ result: AutocompleteResult) -> some View {
        let subtitle: String? = switch SearchSuggestions.secondLine(result) {
        case .text(let text): text
        case .locations(let count): t("palette.commands.search.brand.locationsCount", ["count": Int(count).formatted(.number.locale(locale))])
        case .seeAllLocations: String(localized: "palette.commands.search.brand.seeAll")
        case nil: nil
        }
        return row(
            icon: SearchSuggestions.iconName(result), pack: result.iconPack == "maki" ? .maki : .lucide,
            category: SearchSuggestions.iconCategory(result), title: SearchSuggestions.title(result), subtitle: subtitle,
            imageURL: result.brand?.logoUrl.flatMap(URL.init(string:)),
            badges: result.type == .place ? savedBadges(placeId: result.id) : [],
            bullet: SearchSuggestions.bulletLine(result),
            zoomID: result.type == .place ? "suggestion:\(result.id)" : nil
        ) { open(result) }
    }

    private func recentBadges(_ item: RecentItem) -> [IconLook] {
        if case .place(let entry) = item { return savedBadges(placeId: entry.id) }
        return []
    }

    /// A place result that is also saved shows its collections (`usePlaceBadges`).
    private func savedBadges(placeId: String) -> [IconLook] {
        bookmarks.bookmarks.first { PlaceRoute.primaryPlaceId($0.externalIds) == placeId }.map(badges) ?? []
    }

    private func row(icon: String, pack: IconPack = .lucide, category: String, title: String, subtitle: String?,
                     imageURL: URL? = nil, themeColor: String? = nil, badges: [IconLook] = [],
                     bullet: (line: TransitLineRef, at: Coordinates?)? = nil, zoomID: String? = nil,
                     action: @escaping () -> Void) -> some View {
        Button {
            zoom.sourceID = zoomID
            action()
        } label: {
            HStack(spacing: 12) {
                Group {
                    if let bullet {
                        StationRouteBullet(routeId: bullet.line.routeId, shortName: bullet.line.shortName, longName: bullet.line.longName,
                                           color: bullet.line.color, textColor: bullet.line.textColor,
                                           routeType: RouteType.Value(gtfs: bullet.line.routeType), at: bullet.at, size: .md)
                            .frame(minWidth: ItemIcon.Size.sm.tile)
                    } else if let themeColor {
                        ItemIcon(look: IconLook(icon: icon, iconPack: pack, color: themeColor), size: .sm, shape: .circle)
                    } else {
                        ItemIcon(icon, iconPack: pack, size: .sm, variant: .solid,
                                 customColor: palette.color(category, dark: colorScheme == .dark), shape: .circle, imageURL: imageURL)
                    }
                }
                .overlay(alignment: .topTrailing) {
                    if !badges.isEmpty { IconBadges(looks: badges).offset(x: 6, y: -4) }
                }
                VStack(alignment: .leading, spacing: 1) {
                    Text(verbatim: title)
                        .font(.body.weight(.medium))
                        .foregroundStyle(.primary)
                        .lineLimit(1)
                    if let subtitle {
                        Text(verbatim: subtitle)
                            .font(.subheadline)
                            .foregroundStyle(.secondary)
                            .lineLimit(1)
                    }
                }
                Spacer(minLength: 0)
            }
            .contentShape(.rect)
        }
        .sheetZoomSource(zoomID ?? "")
        .listRowInsets(EdgeInsets(top: 6, leading: 16, bottom: 6, trailing: 16))
        .alignmentGuide(.listRowSeparatorLeading) { _ in 60 }
    }

    // MARK: Frequents

    private func frequentTiles(_ frequents: [Bookmark]) -> some View {
        ScrollView(.horizontal) {
            HStack(spacing: 8) {
                ForEach(frequents) { bookmark in
                    let meta = Frequents.chipMeta(bookmark)
                    Button {
                        onOpen()
                        if let (place, route) = BookmarkSeed.place(bookmark) { scope.places.open(place, route: route) }
                    } label: {
                        HStack(spacing: 8) {
                            ItemIcon(look: meta.look, size: .xs, variant: .ghost)
                            VStack(alignment: .leading, spacing: 0) {
                                Text(verbatim: meta.labelKey.map { String(localized: String.LocalizationValue($0)) } ?? meta.title ?? bookmark.name)
                                    .font(.subheadline.weight(.medium)).foregroundStyle(.primary).lineLimit(1)
                                if let address = bookmark.address?.nilIfEmpty {
                                    Text(verbatim: address).font(.caption).foregroundStyle(.secondary).lineLimit(1)
                                }
                            }
                        }
                        .padding(.horizontal, 10)
                        .frame(width: 160, height: 48, alignment: .leading)
                        .insetCard()
                    }
                    .buttonStyle(.plain)
                    .hoverEffect(.highlight)
                    .contentShape(.hoverEffect, .rect(cornerRadius: 12, style: .continuous))
                }
            }
        }
        .edgeToEdgeScroll()
        .scrollIndicators(.never)
    }

    // MARK: Chips

    private struct Chip: Identifiable {
        var id: String
        var title: String
        var icon: String
        var pack: IconPack
        var category: String
        var route: AppRoute
    }

    private func chips(_ items: [SearchSuggestions.Item]) -> some View {
        let rows = ChipRows.rows(items.map(chip))
        return ScrollView(.horizontal) {
            VStack(alignment: .leading, spacing: 8) {
                ForEach(rows.indices, id: \.self) { index in
                    HStack(spacing: 8) {
                        ForEach(rows[index]) { chip in
                            Button {
                                onOpen()
                                router.push(chip.route)
                            } label: {
                                HStack(spacing: 6) {
                                    ItemIcon(chip.icon, iconPack: chip.pack, size: .xs, variant: .solid,
                                             customColor: palette.color(chip.category, dark: colorScheme == .dark), shape: .circle)
                                    Text(verbatim: chip.title).lineLimit(1)
                                }
                            }
                            .actionButton()
                            .buttonBorderShape(.capsule)
                            .controlSize(.small)
                            .tint(.primary)
                        }
                    }
                }
            }
        }
        .edgeToEdgeScroll()
        .scrollIndicators(.never)
    }

    /// The category store's name and colour first, then the common list's, then the result's own.
    private func chip(_ item: SearchSuggestions.Item) -> Chip {
        switch item {
        case .common(let common):
            let stored = categories.category(id: common.id)
            let label = String(localized: String.LocalizationValue(common.labelKey))
            return Chip(id: common.id, title: label, icon: common.icon, pack: .lucide, category: common.category,
                        route: SearchResults.route(categoryId: common.id, categoryName: stored?.name ?? label,
                                                   categoryIconCategory: stored?.iconCategory ?? common.category))
        case .recent(let item):
            return Chip(id: item.identity, title: item.label, icon: "History", pack: .lucide, category: "default", route: .map)
        case .frequent(let bookmark):
            return Chip(id: bookmark.id, title: bookmark.name, icon: bookmark.icon, pack: bookmark.iconPack, category: "default", route: .map)
        case .result(let result):
            let stored = categories.category(id: result.id)
            let common = CommonCategories.category(id: result.id)
            let commonLabel = common.map { String(localized: String.LocalizationValue($0.labelKey)) }
            return Chip(id: result.id, title: result.title, icon: SearchSuggestions.iconName(result),
                        pack: result.iconPack == "maki" ? .maki : .lucide, category: SearchSuggestions.iconCategory(result),
                        route: SearchResults.route(categoryId: result.id, categoryName: stored?.name ?? commonLabel ?? result.title,
                                                   categoryIconCategory: stored?.iconCategory ?? common?.category ?? result.iconCategory))
        }
    }

    // MARK: Opening

    private func open(_ result: AutocompleteResult) {
        onOpen()
        switch result.type {
        case .brand:
            router.push(SearchResults.brandRoute(brandKey: result.brand?.brandKey ?? result.id, brandName: result.brand?.name ?? result.title))
        case .transitStop:
            Task { await openStop(result) }
        case .place:
            scope.places.open(SearchResults.place(from: result), route: PlaceRoute.route(for: result.id))
        default:
            router.push(PlaceRoute.route(for: result.id))
        }
    }

    /// The OSM station Portolan matched the stop to, else its name and coordinates.
    private func openStop(_ result: AutocompleteResult) async {
        let point = result.lat.flatMap { lat in result.lng.map { Coordinates(lat: lat, lng: $0) } }
        await PortolanStore.shared.ensureStopIndex(at: point)
        let osm = PortolanStore.shared.osm(feedOnestopId: result.transitStop?.feedOnestopId, stopId: result.transitStop?.stopId, at: point)
        router.push(PlaceRoute.stationRoute(osm: osm) ?? PlaceRoute.transitStopRoute(name: result.title, lat: result.lat ?? 0, lng: result.lng ?? 0))
    }

    private func openBrowse(_ intent: QueryIntent) {
        guard let category = intent.category,
              case .searchResults(var query) = SearchResults.route(categoryId: category.id, categoryName: category.name)
        else { return }
        onOpen()
        query.filterParams = FilterQuery.prefixed(QueryIntentFilters.filters(for: intent))
        router.push(.searchResults(query))
    }
}

private extension SearchSuggestions.Item {
    var result: AutocompleteResult? {
        if case .result(let result) = self { result } else { nil }
    }

    var frequent: Bookmark? {
        if case .frequent(let bookmark) = self { bookmark } else { nil }
    }

    var recent: RecentItem? {
        if case .recent(let item) = self { item } else { nil }
    }
}
