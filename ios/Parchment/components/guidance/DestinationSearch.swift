import ParchmentKit
import SwiftUI

/// Where to? while roaming (`DestinationSearch.vue`): places as they're typed, and Go starts guidance there.
struct DestinationSearch: View {
    let store: GuidanceStore
    let onDone: () -> Void

    @State private var query = ""
    @State private var results: [AutocompleteResult] = []
    @State private var isLoading = false
    @State private var going: String?
    @FocusState private var focused: Bool
    @Environment(\.colorScheme) private var colorScheme

    private static let placeTypes: Set<SearchResultType> = [.place, .bookmark, .transitStop]

    var body: some View {
        List {
            Section {
                HStack(spacing: 8) {
                    Image(systemName: "magnifyingglass").foregroundStyle(.secondary)
                    TextField("guidance.free.searchPlaceholder", text: $query)
                        .focused($focused)
                        .submitLabel(.search)
                        .autocorrectionDisabled()
                }
                .frame(minHeight: 44)
            }
            Section {
                if isLoading && results.isEmpty {
                    HStack { Spacer(); ProgressView(); Spacer() }.frame(minHeight: 88).listRowBackground(Color.clear)
                } else if !isLoading && results.isEmpty && !query.trimmingCharacters(in: .whitespaces).isEmpty {
                    ContentUnavailableView("guidance.free.empty", systemImage: "magnifyingglass").listRowBackground(Color.clear)
                } else {
                    ForEach(results) { result in row(result) }
                }
            }
        }
        .listSectionSpacing(.compact)
        .contentMargins(.top, 4, for: .scrollContent)
        .navigationTitle("guidance.free.whereTo")
        .navigationBarTitleDisplayMode(.inline)
        .onAppear { focused = true }
        .task(id: query) { await search(query) }
    }

    private func row(_ result: AutocompleteResult) -> some View {
        Button { go(result) } label: {
            HStack(spacing: 12) {
                ItemIcon(result.icon ?? "map-pin", iconPack: result.iconPack == "maki" ? .maki : .lucide, size: .sm, variant: .solid,
                         customColor: CategoryPaletteStore.shared.color(result.iconCategory ?? "default", dark: colorScheme == .dark), shape: .circle)
                VStack(alignment: .leading, spacing: 1) {
                    Text(verbatim: result.title).lineLimit(1)
                    if let description = result.description {
                        Text(verbatim: description).font(.subheadline).foregroundStyle(.secondary).lineLimit(1)
                    }
                }
                Spacer(minLength: 8)
                if going == result.id {
                    ProgressView()
                } else {
                    Text("guidance.free.go").font(.subheadline.weight(.semibold)).foregroundStyle(.tint)
                }
            }
            .frame(minHeight: 44)
        }
        .tint(.primary)
        .disabled(going != nil)
    }

    private func search(_ text: String) async {
        let trimmed = text.trimmingCharacters(in: .whitespaces)
        guard !trimmed.isEmpty else {
            results = []
            isLoading = false
            return
        }
        try? await Task.sleep(for: .milliseconds(200))
        guard !Task.isCancelled, let near = store.puck?.position ?? store.followed?.points.first else { return }
        isLoading = true
        let found = try? await SearchService.shared.autocomplete(trimmed, near: near)
        guard !Task.isCancelled else { return }
        results = (found?.results ?? []).filter { Self.placeTypes.contains($0.type) && $0.lat != nil && $0.lng != nil }
        isLoading = false
    }

    private func go(_ result: AutocompleteResult) {
        guard going == nil, let lat = result.lat, let lng = result.lng else { return }
        going = result.id
        Task {
            let started = await store.headTo(AddedStop(label: result.title, location: Coordinates(lat: lat, lng: lng)),
                                             placeId: result.type == .place ? result.id : nil)
            going = nil
            if started { onDone() } else { BannerStore.shared.error(t("guidance.free.goFailed")) }
        }
    }
}
