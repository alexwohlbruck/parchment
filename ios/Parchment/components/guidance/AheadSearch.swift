import SwiftUI

/// Searching the route still ahead (`AheadSearch.vue`): a query or a category, then the places found with how far
/// ahead they are and the detour. Adding one reroutes through it.
struct AheadSearch: View {
    let store: GuidanceStore
    let onFound: () -> Void
    let onDone: () -> Void

    @State private var query = ""
    @State private var active: AheadCategoryKey?
    @State private var results: [AheadResult] = []
    @State private var phase = Phase.idle
    @State private var adding: String?
    @State private var task: Task<Void, Never>?

    private enum Phase { case idle, loading, done, failed }

    private let app = AppStore.shared
    private let markers = GuidanceResultsStore.shared

    private var free: Bool { store.roam != nil }

    private var mode: String { store.puck.flatMap { store.session?.route.segment(at: $0.s)?.mode } ?? store.travelMode ?? "driving" }

    var body: some View {
        List {
            Section {
                HStack(spacing: 8) {
                    Image(systemName: "magnifyingglass").foregroundStyle(.secondary)
                    TextField(LocalizedStringKey(free ? "guidance.free.ahead.placeholder" : "guidance.ahead.placeholder"), text: $query)
                        .submitLabel(.search)
                        .onSubmit(submit)
                }
                .frame(minHeight: 44)
            }
            Section {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(AlongRouteCategories.aheadCategories(for: mode), id: \.self) { key in
                            Button { pick(key) } label: {
                                Label(LocalizedStringKey(String("guidance.ahead.categories.\(key.rawValue)")), systemImage: key.symbol)
                                    .font(.subheadline.weight(.medium))
                                    .padding(.horizontal, 4)
                                    .frame(minHeight: 32)
                            }
                            .buttonStyle(.bordered)
                            .buttonBorderShape(.capsule)
                            .tint(active == key ? Theme.primary : .secondary)
                        }
                    }
                    .padding(.horizontal, 20)
                }
                .listRowInsets(EdgeInsets())
                .listRowBackground(Color.clear)
            }
            Section { content }
        }
        .listSectionSpacing(.compact)
        .contentMargins(.top, 4, for: .scrollContent)
        .navigationTitle(LocalizedStringKey(free ? "guidance.free.ahead.title" : "guidance.ahead.title"))
        .navigationBarTitleDisplayMode(.inline)
        .onDisappear {
            task?.cancel()
            markers.clear()
        }
        #if DEBUG
        .task {
            try? await Task.sleep(for: .seconds(1.5))
            for part in (LaunchOptions.expand ?? "").split(separator: ",") where part.hasPrefix("ahead:") {
                if let key = AheadCategoryKey(rawValue: String(part.dropFirst(6))) { pick(key) } else { query = String(part.dropFirst(6)); submit() }
            }
        }
        #endif
    }

    @ViewBuilder
    private var content: some View {
        switch phase {
        case .idle:
            EmptyView()
        case .loading:
            HStack { Spacer(); ProgressView(); Spacer() }.frame(minHeight: 88).listRowBackground(Color.clear)
        case .failed:
            message("guidance.ahead.failed", systemImage: "exclamationmark.triangle")
        case .done where results.isEmpty:
            message(LocalizedStringKey(free ? "guidance.free.ahead.empty" : "guidance.ahead.empty"), systemImage: "magnifyingglass")
        case .done:
            ForEach(results) { result in row(result) }
        }
    }

    private func message(_ key: LocalizedStringKey, systemImage: String) -> some View {
        ContentUnavailableView(key, systemImage: systemImage).listRowBackground(Color.clear)
    }

    private func row(_ result: AheadResult) -> some View {
        HStack(spacing: 12) {
            PlaceGlyph(place: result.place)
            VStack(alignment: .leading, spacing: 2) {
                Text(verbatim: SearchResults.name(result.place)).lineLimit(1)
                Text(verbatim: detail(result)).font(.subheadline).foregroundStyle(.secondary).monospacedDigit().lineLimit(1)
            }
            Spacer(minLength: 8)
            Button { add(result) } label: {
                if adding == result.id { ProgressView() } else { Text(LocalizedStringKey(free ? "guidance.free.go" : "guidance.ahead.add")) }
            }
            .buttonStyle(.bordered)
            .buttonBorderShape(.capsule)
            .controlSize(.small)
            .disabled(adding != nil)
        }
        .frame(minHeight: 44)
    }

    private func detail(_ result: AheadResult) -> String {
        let distance = GuidanceDisplay.bannerDistance(result.alongDistance, metric: app.unitSystem == .metric)
        var parts = [t("guidance.ahead.ahead", ["distance": "\(distance.value) \(t("guidance.units.\(distance.unit.rawValue)"))"])]
        if let detour = result.detourSeconds {
            parts.append(detour < 60 ? t("guidance.ahead.onTheWay") : t("guidance.ahead.detour", ["duration": DurationFormat.compact(detour)]))
        }
        return parts.joined(separator: " · ")
    }

    private func pick(_ key: AheadCategoryKey) {
        active = key
        query = ""
        run(categories: key.presetIds)
    }

    private func submit() {
        let text = query.trimmingCharacters(in: .whitespaces)
        guard !text.isEmpty else { return }
        active = nil
        run(query: text)
    }

    private func run(query: String? = nil, categories: [String]? = nil) {
        guard let route = store.followed else { return }
        let ahead = route.ahead(of: store.puck?.s ?? 0)
        task?.cancel()
        phase = .loading
        task = Task {
            do {
                let found = try await RouteSearchService.shared.ahead(route: ahead, mode: mode, query: query, categories: categories)
                guard !Task.isCancelled else { return }
                results = found
                phase = .done
                markers.show(found.map(\.place)) { id in
                    if let result = found.first(where: { $0.id == id }) { add(result) }
                }
                if !found.isEmpty { onFound() }
            } catch {
                guard !Task.isCancelled else { return }
                results = []
                markers.clear()
                phase = .failed
            }
        }
    }

    private func add(_ result: AheadResult) {
        guard adding == nil, let location = result.place.geometry?.value.center else { return }
        adding = result.id
        Task {
            let stop = AddedStop(label: SearchResults.name(result.place), location: location)
            let added = free ? await store.headTo(stop, placeId: result.place.id) : await store.addStop(stop)
            adding = nil
            if added { onDone() } else { BannerStore.shared.error(t(free ? "guidance.free.goFailed" : "guidance.ahead.addFailed")) }
        }
    }
}

private extension AheadCategoryKey {
    var symbol: String {
        switch self {
        case .fuel: "fuelpump.fill"
        case .charging: "bolt.car.fill"
        case .coffee: "cup.and.saucer.fill"
        case .food: "fork.knife"
        case .restrooms: "toilet.fill"
        case .parking: "parkingsign"
        case .water: "drop.fill"
        case .bikeRepair: "wrench.and.screwdriver.fill"
        }
    }
}
