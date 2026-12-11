import ParchmentKit
import SwiftUI

/// Search results for a text, category or brand search, as `views/search/Search.vue`: the list in the content sheet
/// while the map shows them as badges.
struct SearchView: View {
    let route: AppRoute

    @Environment(\.locale) private var locale
    @State private var isNearEnd = false

    private let store = SearchStore.shared
    private let service = SearchResultsService.shared
    private let categories = CategoryStore.shared
    private let palette = CategoryPaletteStore.shared

    /// Within this many points of the end, the next page loads.
    private static let loadMargin: CGFloat = 400

    private var query: SearchQuery {
        if case .searchResults(let query) = route { query } else { SearchQuery() }
    }

    private var kind: SearchResultsService.Kind { .init(query) }
    private var isCurrent: Bool { store.route == route }
    private var places: [Place] { isCurrent ? store.filteredResults : [] }

    var body: some View {
        List {
            if isCurrent, store.hasFinished || store.hasResults {
                Section { SearchFilterBar(isCategory: isCategory) }
                    .listRowInsets(EdgeInsets(top: 0, leading: 16, bottom: 2, trailing: 0))
                    .listRowSeparator(.hidden)
                    .listRowBackground(Color.clear)
            }
            rows
        }
        .listStyle(.plain)
        .animation(.smooth, value: places.map(\.id))
        .scrollContentBackground(.hidden)
        .overlay { emptyState }
        .navigationTitle(title)
        .navigationSubtitle(subtitle)
        .onScrollGeometryChange(for: Bool.self) { geometry in
            geometry.contentSize.height - geometry.containerSize.height - geometry.contentOffset.y < Self.loadMargin
        } action: { _, nearEnd in
            isNearEnd = nearEnd
            if nearEnd { service.loadMore() }
        }
        .onChange(of: store.results.count) { if isNearEnd { service.loadMore() } }
        .onChange(of: store.hasMore) { if isNearEnd { service.loadMore() } }
        .onChange(of: store.isSearching) { _, searching in
            guard !searching, isCurrent, store.error == nil else { return }
            let count = store.filteredResults.count
            AccessibilityAnnouncer.announce(count == 0 ? String(localized: "place.list.empty") : t("search.results.count", ["n": count], count: count))
        }
        .task { await service.open(route) }
        .task(id: palette.palette.isEmpty) { await palette.refreshIfStale() }
        .onDisappear { service.disappeared(route) }
    }

    private var isCategory: Bool { if case .category = kind { true } else { false } }

    // MARK: Rows

    @ViewBuilder
    private var rows: some View {
        if isCurrent, store.isSearching, places.isEmpty, store.error == nil {
            ForEach(0..<6, id: \.self) { _ in PlaceRow(place: Self.skeleton).redacted(reason: .placeholder).shimmering() }
                .listRowInsets(Self.rowInsets)
                .allowsHitTesting(false)
        } else {
            let unlisted = store.unlistedHoursStart ?? places.count
            if isCurrent, store.shownOffline {
                OfflineDataNotice(text: "offlineMaps.notice.search")
                    .listRowInsets(Self.rowInsets)
                    .listRowSeparator(.hidden)
                    .listRowBackground(Color.clear)
            }
            Section {
                ForEach(places.prefix(unlisted), id: \.id) { row($0) }
            }
            if unlisted < places.count {
                Section {
                    ForEach(places.suffix(from: unlisted), id: \.id) { row($0) }
                } header: {
                    Text("search.hours.notListed")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(.secondary)
                }
            }
            if store.isLoadingMore {
                ProgressView()
                    .frame(maxWidth: .infinity)
                    .listRowSeparator(.hidden)
            }
            if let findOnWeb, !places.isEmpty, !store.hasMore {
                FindOnWebRow(query: findOnWeb).listRowInsets(Self.rowInsets)
            }
        }
    }

    private func row(_ place: Place) -> some View {
        PlaceRow(place: place, route: PlaceRoute.resultRoute(place))
            .listRowInsets(Self.rowInsets)
    }

    private static let rowInsets = EdgeInsets(top: 6, leading: 16, bottom: 6, trailing: 16)

    private static let skeleton: Place = {
        var place = Place(id: "skeleton")
        place.name = AttributedValue(value: "Placeholder place", sourceId: "local")
        place.placeType = AttributedValue(value: "Placeholder", sourceId: "local")
        place.address = AttributedValue(value: Address(street1: "000 Placeholder Street"), sourceId: "local")
        return place
    }()

    // MARK: States

    @ViewBuilder
    private var emptyState: some View {
        if isCurrent, places.isEmpty, !store.isLoading {
            if store.isOffline {
                ContentUnavailableView {
                    Label("offline.emptyState.title", systemImage: "wifi.slash")
                } description: {
                    Text("offline.emptyState.description")
                } actions: {
                    Button("offline.retry") { service.retry() }.buttonStyle(.bordered)
                }
            } else if let error = store.error {
                ContentUnavailableView {
                    Label("search.error.title", systemImage: "exclamationmark.triangle")
                } description: {
                    Text(verbatim: error)
                } actions: {
                    Button("offline.retry") { service.retry() }.buttonStyle(.bordered)
                }
            } else if store.hasFinished, let findOnWeb {
                VStack(spacing: 16) {
                    ContentUnavailableView("place.list.empty", systemImage: "magnifyingglass")
                        .fixedSize(horizontal: false, vertical: true)
                    FindOnWebRow(query: findOnWeb).padding(.horizontal, 16)
                    Spacer()
                }
                .padding(.top, 32)
            } else if store.hasFinished {
                ContentUnavailableView("place.list.empty", systemImage: "magnifyingglass",
                                       description: Text("place.list.emptyDescription"))
            }
        }
    }

    /// The text a finished, online text search offers to look up on the web, while Ask is offered.
    private var findOnWeb: String? {
        guard isCurrent, case .text(let text) = kind, store.hasFinished, !store.shownOffline, !store.isLoading,
              !ConnectivityStore.shared.isOffline, AskStore.shared.isOffered
        else { return nil }
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        return trimmed.isEmpty ? nil : trimmed
    }

    // MARK: Header

    private var title: String {
        switch kind {
        case .text: String(localized: "search.results.title")
        case .category(let id):
            SearchPaging.categoryTitle(categoryId: id, categoryName: query.categoryName, storeName: categories.category(id: id)?.name)
        case .brand(let key, let name): (isCurrent ? store.brand?.name : nil) ?? name ?? key
        }
    }

    private var subtitle: Text {
        if isCurrent, store.isRefreshing { return Text("search.results.updating") }
        if case .brand = kind, isCurrent, let count = store.brand?.locationCount {
            return Text(verbatim: t("place.brand.locationsCount", ["count": Int(count).formatted(.number.locale(locale))]))
        }
        return Text(verbatim: "")
    }
}
