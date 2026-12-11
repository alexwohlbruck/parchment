import ParchmentKit
import SwiftUI

/// `SetFrequentDialog.vue`: search for a place to use as Home, Work, School or a named frequent.
struct SetFrequentSheet: View {
    let type: FrequentType

    @Environment(\.dismiss) private var dismiss
    @State private var query = ""
    @State private var name = ""
    @State private var results: [AutocompleteResult] = []
    @State private var isLoading = false
    @State private var hasSearched = false
    @FocusState private var nameFocused: Bool
    @FocusState private var searchFocused: Bool

    private let saved = SavedPlaceActions()
    private let search = SearchService.shared
    @Environment(MapStore.self) private var map

    private var label: String { String(localized: String.LocalizationValue(Frequents.meta(type).labelKey)) }

    var body: some View {
        NavigationStack {
            List {
                Section {
                    header
                }
                .listRowBackground(Color.clear)
                if type == .custom {
                    Section("dashboard.yourPlaces.customName") {
                        TextField("dashboard.yourPlaces.customNamePlaceholder", text: $name)
                            .focused($nameFocused)
                    }
                }
                Section {
                    if isLoading && results.isEmpty {
                        HStack { Spacer(); ProgressView(); Spacer() }
                    } else if query.trimmingCharacters(in: .whitespaces).isEmpty {
                        Text("dashboard.yourPlaces.searchHint").foregroundStyle(.secondary)
                    } else if hasSearched && results.isEmpty {
                        Text("dashboard.yourPlaces.noResults").foregroundStyle(.secondary)
                    }
                    ForEach(results) { result in
                        Button { pick(result) } label: {
                            HStack(spacing: 12) {
                                ItemIcon(SearchSuggestions.iconName(result), iconPack: IconPack(rawValue: result.iconPack ?? "") ?? .lucide,
                                         size: .sm, variant: .ghost,
                                         customColor: CategoryPaletteStore.shared.color(SearchSuggestions.iconCategory(result), dark: false))
                                VStack(alignment: .leading, spacing: 1) {
                                    Text(verbatim: result.title).foregroundStyle(.primary).lineLimit(1)
                                    if let description = result.description?.nilIfEmpty {
                                        Text(verbatim: description).font(.footnote).foregroundStyle(.secondary).lineLimit(1)
                                    }
                                }
                            }
                        }
                        .tint(.primary)
                    }
                }
            }
            .searchable(text: $query, placement: .navigationBarDrawer(displayMode: .always), prompt: Text("dashboard.yourPlaces.searchPlaceholder"))
            .searchFocused($searchFocused)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("general.cancel", role: .cancel) { dismiss() }
                }
            }
        }
        .sheetDetents([.large])
        .task(id: query) { await autocomplete() }
        .onAppear {
            if type == .custom { nameFocused = true } else { searchFocused = true }
        }
    }

    private var header: some View {
        let meta = Frequents.meta(type)
        return VStack(spacing: 8) {
            ItemIcon(meta.icon, color: ThemeColor(rawValue: meta.color) ?? .cobalt, size: .lg, variant: .ghost)
            Text(type == .custom ? String(localized: "dashboard.yourPlaces.setCustomTitle") : t("dashboard.yourPlaces.setTitle", ["label": label]))
                .font(.headline)
            Text(type == .custom ? String(localized: "dashboard.yourPlaces.setCustomDescription")
                 : t("dashboard.yourPlaces.setDescription", ["label": label]))
                .font(.subheadline)
                .foregroundStyle(.secondary)
                .multilineTextAlignment(.center)
        }
        .frame(maxWidth: .infinity)
    }

    /// 12's autocomplete around the map centre, 150 ms after the last keystroke; categories are left out.
    private func autocomplete() async {
        let trimmed = query.trimmingCharacters(in: .whitespaces)
        guard !trimmed.isEmpty else {
            results = []
            hasSearched = false
            return
        }
        try? await Task.sleep(for: SearchSuggestionsModel.debounce)
        guard !Task.isCancelled else { return }
        isLoading = true
        defer { isLoading = false }
        let center = map.engine?.center ?? Coordinates(lat: 0, lng: 0)
        let response = try? await search.autocomplete(trimmed, near: center)
        guard !Task.isCancelled else { return }
        results = (response?.results ?? []).filter { $0.type != .category && $0.type != .brand }
        hasSearched = true
    }

    private func pick(_ result: AutocompleteResult) {
        Task {
            await saved.setFrequent(type, for: Self.target(result), name: type == .custom ? name : nil)
            dismiss()
        }
    }

    /// The address is the part of the description after ` · `; the ids come from the result id (`deriveExternalIds`).
    static func target(_ result: AutocompleteResult) -> SavedPlaceActions.Target {
        var place = Place(id: result.id)
        place.externalIds = Frequents.deriveExternalIds(result.id)
        let stamp = ISODate.format(.now)
        place.name = AttributedValue(value: result.title, sourceId: "search", timestamp: stamp)
        if let lat = result.lat, let lng = result.lng {
            place.geometry = AttributedValue(value: PlaceGeometry(type: .point, center: Coordinates(lat: lat, lng: lng)), sourceId: "search", timestamp: stamp)
        }
        if let icon = result.icon {
            place.icon = PlaceIcon(category: result.iconCategory ?? "default", icon: icon, iconPack: result.iconPack ?? "lucide")
        }
        var target = SavedPlaceActions.Target(place: place)
        if case .success(var fields) = target.fields,
           let address = result.description?.components(separatedBy: " · ").dropFirst().joined(separator: " · ").nilIfEmpty {
            fields["address"] = .string(address)
            target.fields = .success(fields)
        }
        return target
    }
}

/// `BookmarkForm.vue` in a sheet: the name and whether it's a frequent.
struct BookmarkForm: View {
    let bookmark: Bookmark

    @Environment(\.dismiss) private var dismiss
    @State private var name: String
    @State private var frequent: FrequentType?
    @State private var isSaving = false

    private let saved = SavedPlaceActions()

    init(bookmark: Bookmark) {
        self.bookmark = bookmark
        _name = State(initialValue: bookmark.name)
        _frequent = State(initialValue: bookmark.frequentType)
    }

    var body: some View {
        NavigationStack {
            Form {
                Section("general.name") {
                    TextField("library.form.placeholders.bookmarkName", text: $name)
                }
                Section {
                    Picker("library.form.frequent", selection: $frequent) {
                        Text("library.form.placeholders.bookmarkType").tag(FrequentType?.none)
                        ForEach(FrequentType.allCases, id: \.self) { type in
                            Text(LocalizedStringKey(Frequents.meta(type).labelKey)).tag(FrequentType?.some(type))
                        }
                    }
                }
            }
            .navigationTitle("library.dialog.editBookmark.title")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("general.cancel", role: .cancel) { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("general.save") {
                        isSaving = true
                        Task {
                            let ok = await saved.edit(bookmark, name: name.trimmingCharacters(in: .whitespaces), frequentType: frequent)
                            isSaving = false
                            if ok { dismiss() }
                        }
                    }
                    .disabled(name.trimmingCharacters(in: .whitespaces).isEmpty || isSaving)
                }
            }
        }
        .sheetDetents([.medium])
    }
}
