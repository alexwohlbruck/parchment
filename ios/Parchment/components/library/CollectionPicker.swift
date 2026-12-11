import ParchmentKit
import SwiftUI

/// `CollectionPicker.vue`: Home, Work and School, then every collection the place can be filed in, toggled with a
/// tap, and Create new collection. Opened from a place, or from a saved place's row without the frequents.
struct CollectionPicker: View {
    let target: SavedPlaceActions.Target
    var showsFrequents = true

    @Environment(\.dismiss) private var dismiss
    @State private var query = ""
    @State private var order: [String: Int] = [:]
    @State private var createdDuringVisit: [String] = []
    @State private var actions = CollectionActions()
    @State private var feedback = 0

    private let saved = SavedPlaceActions()
    private let store = CollectionsStore.shared

    var body: some View {
        NavigationStack {
            List {
                if showsFrequents {
                    Section { frequents }
                        .listRowBackground(Color.clear)
                        .listRowInsets(EdgeInsets(top: 0, leading: 16, bottom: 0, trailing: 16))
                }
                Section {
                    ForEach(rows) { collection in row(collection) }
                    if rows.isEmpty {
                        Text(query.isEmpty ? String(localized: "library.empty.noCollections")
                             : t("library.empty.searchResults", ["entityPlural": String(localized: "library.entities.collections.title.plural")]))
                            .foregroundStyle(.secondary)
                    }
                    Button { actions.create() } label: {
                        HStack(spacing: 12) {
                            Image(systemName: "plus")
                                .font(.footnote.weight(.semibold))
                                .frame(width: 28, height: 28)
                                .background(.fill.tertiary, in: .rect(cornerRadius: 7, style: .continuous))
                            Text("library.actions.createNewCollection")
                        }
                    }
                }
            }
            .listStyle(.insetGrouped)
            .searchable(text: $query, placement: .navigationBarDrawer(displayMode: .always), prompt: Text("library.actions.searchCollections"))
            .navigationTitle("library.actions.addToCollection")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("general.done") { dismiss() }
                }
            }
        }
        .sheetDetents([.medium, .large])
        .sensoryFeedback(.selection, trigger: feedback)
        .collectionActions(actions)
        .onAppear {
            order = CollectionDisplay.pickerOrder(store.collections, lastSavedId: store.lastSavedId)
            actions.onCreated = { created in
                createdDuringVisit.append(created.id)
                Task { await saved.toggle(created, for: target) }
            }
        }
        .task { await saved.loadPrivatePoints() }
    }

    private var memberships: Set<String> { Set(saved.collectionIds(for: target)) }

    /// Writable and open; archived ones only when the place is already in them. The order is frozen on open, and
    /// collections made during this visit go last.
    private var rows: [Collection] {
        let inPlace = memberships
        return store.collections
            .filter { $0.canWrite && !$0.locked && (!$0.isArchived || inPlace.contains($0.id)) }
            .filter { LibrarySearch.matches(query, fields: [$0.name]) }
            .sorted { rank($0) < rank($1) }
    }

    private func rank(_ collection: Collection) -> Int {
        if let created = createdDuringVisit.firstIndex(of: collection.id) { return Int.max / 2 + created }
        return order[collection.id] ?? Int.max / 4
    }

    private func row(_ collection: Collection) -> some View {
        let checked = memberships.contains(collection.id)
        return Button {
            feedback += 1
            Task { await saved.toggle(collection, for: target) }
        } label: {
            HStack(spacing: 12) {
                BadgedIcon(look: CollectionDisplay.icon(collection), size: .xs) {
                    if collection.id == store.lastSavedId {
                        Image(systemName: "clock.fill").font(.system(size: 8, weight: .bold)).foregroundStyle(.secondary)
                            .padding(1.5).background(Color(.systemBackground), in: .circle)
                    }
                }
                .frame(width: 28, height: 28)
                .background(ThemeColor(rawValue: collection.iconColor ?? "cobalt")?.ghost.background ?? Color.clear,
                            in: .rect(cornerRadius: 7, style: .continuous))
                Text(verbatim: CollectionDisplay.title(collection)).foregroundStyle(.primary)
                if collection.isPrivate {
                    Image(systemName: "lock.fill").font(.caption2).foregroundStyle(.secondary)
                }
                Spacer(minLength: 0)
                if checked {
                    Image(systemName: "checkmark").font(.body.weight(.semibold)).foregroundStyle(Theme.primary)
                }
            }
        }
        .tint(.primary)
        .accessibilityAddTraits(checked ? .isSelected : [])
    }

    /// Three equal buttons; the place's current type is highlighted, and tapping it clears it.
    private var frequents: some View {
        let current = saved.bookmark(for: target)?.frequentType
        return HStack(spacing: 8) {
            ForEach(Frequents.canonical, id: \.self) { type in
                let meta = Frequents.meta(type)
                let active = current == type
                Button {
                    feedback += 1
                    Task {
                        if active, let bookmark = saved.bookmark(for: target) {
                            await saved.clearFrequent(bookmark)
                        } else {
                            await saved.setFrequent(type, for: target)
                        }
                    }
                } label: {
                    HStack(spacing: 6) {
                        ItemIcon(meta.icon, color: ThemeColor(rawValue: meta.color) ?? .cobalt, size: .xs, variant: .ghost)
                        Text(LocalizedStringKey(meta.labelKey)).lineLimit(1)
                    }
                    .frame(maxWidth: .infinity)
                }
                .modifier(FrequentButtonStyle(active: active))
                .accessibilityAddTraits(active ? .isSelected : [])
            }
        }
        .controlSize(.regular)
    }
}

private struct FrequentButtonStyle: ViewModifier {
    let active: Bool

    func body(content: Content) -> some View {
        if active {
            content.buttonStyle(.borderedProminent)
        } else {
            content.buttonStyle(.bordered).tint(.primary)
        }
    }
}

/// `PlaceCollections.vue`: the collections a place is in, as chips that open them.
struct PlaceCollections: View {
    let place: Place

    private let saved = SavedPlaceActions()
    private let store = CollectionsStore.shared
    @Environment(Router.self) private var router

    var body: some View {
        content.task { await saved.loadPrivatePoints() }
    }

    @ViewBuilder
    private var content: some View {
        let ids = saved.collectionIds(for: SavedPlaceActions.Target(place: place))
        let collections = ids.compactMap { store.collection($0) }
        if !collections.isEmpty {
            VStack(alignment: .leading, spacing: 8) {
                SectionHeader(title: "place.collections.savedIn")
                FlowLayout(spacing: 8) {
                    ForEach(collections) { collection in
                        Button { router.push(.collection(id: collection.id)) } label: {
                            HStack(spacing: 6) {
                                ItemIcon(look: CollectionDisplay.icon(collection), size: .xs, shape: .circle)
                                Text(verbatim: CollectionDisplay.title(collection)).font(.subheadline)
                            }
                            .padding(.leading, 4)
                            .padding(.trailing, 10)
                            .frame(height: 30)
                            .background(.fill.tertiary, in: .capsule)
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
        }
    }
}
