import ParchmentKit
import SwiftUI

/// `OfflineMaps.vue`: the selected server's saved areas, their rectangles on the map, and the storage they use.
struct OfflineMapsView: View {
    @Environment(MapStore.self) private var map
    @Environment(Router.self) private var router
    let route: AppRoute

    @State private var renaming: OfflineRegion?
    @State private var name = ""
    @State private var deleting: OfflineRegion?
    @State private var pickingDate: OfflineRegion?
    @State private var syncToWatch = WatchLinkService.shared.syncsOfflineAreas

    private let store = OfflineStore.shared

    var body: some View {
        Group {
            if store.regions.isEmpty {
                empty
            } else {
                list
            }
        }
        .pageBar(title: Text("offlineMaps.title")) {
            if !store.regions.isEmpty {
                Button("offlineMaps.create", systemImage: "plus") { router.push(.offlineMapsNew) }
            }
        }
        .alert("offlineMaps.rename.title", isPresented: Binding(get: { renaming != nil }, set: { if !$0 { renaming = nil } })) {
            TextField("offlineMaps.rename.title", text: $name)
            Button("general.save") { if let renaming { store.rename(renaming.id, to: name) } }
            Button("general.cancel", role: .cancel) {}
        }
        .confirmationDialog("offlineMaps.delete.title", isPresented: Binding(get: { deleting != nil }, set: { if !$0 { deleting = nil } }),
                            titleVisibility: .visible, presenting: deleting) { region in
            Button("general.delete", role: .destructive) { Task { await store.remove(region.id) } }
        } message: { region in
            Text(verbatim: t("offlineMaps.delete.description", ["name": region.name]))
        }
        .sheet(item: $pickingDate) { region in
            KeepUntilDateSheet(initial: region.keepUntil) { store.setKeepUntil(region.id, $0) }
        }
        .sensoryFeedback(.success, trigger: store.readyCount)
        .suppressesPoiTaps()
        .onAppear {
            store.overlay = .init()
            store.refreshFreeSpace()
            showAll()
        }
        .onDisappear { store.overlay = nil }
    }

    private var list: some View {
        List {
            Group {
                Section {
                    ForEach(store.regions) { region in
                        RegionRow(region: region, actions: actions)
                    }
                } footer: {
                    if store.usedBytes > 0 {
                        Text(verbatim: t("offlineMaps.storage", ["used": FormatBytes.format(Double(store.usedBytes)),
                                                                "free": FormatBytes.format(Double(store.freeBytes))]))
                    }
                }
                if WatchLinkService.shared.hasWatch {
                    Section {
                        Toggle("watch.offline.syncToWatch", isOn: $syncToWatch)
                    }
                }
            }
            .platterRows()
        }
        .onChange(of: syncToWatch) { _, on in WatchLinkService.shared.syncsOfflineAreas = on }
        .onChange(of: store.regions.map(\.id)) { WatchLinkService.shared.republish() }
        .listStyle(.insetGrouped)
        .groupedList()
        .environment(\.defaultMinListRowHeight, 44)
        .contentMargins(.top, 8, for: .scrollContent)
    }

    private var empty: some View {
        ContentUnavailableView {
            Label("offlineMaps.empty.title", systemImage: "icloud.and.arrow.down")
        } description: {
            Text("offlineMaps.empty.description")
        } actions: {
            Button("offlineMaps.create") { router.push(.offlineMapsNew) }
                .actionButton(.primary)
                .buttonBorderShape(.capsule)
        }
    }

    private var actions: RegionRowActions {
        RegionRowActions(
            rename: { region in
                name = region.name
                renaming = region
            },
            delete: { deleting = $0 },
            pickDate: { pickingDate = $0 },
            press: { id in
                if store.overlay != nil, store.overlay?.highlighted != id { store.overlay = .init(highlighted: id) }
            }
        )
    }

    /// Frames every listed area; with none, the camera stays.
    private func showAll() {
        let corners = store.regions.flatMap { [Coordinates(lat: $0.bounds.south, lng: $0.bounds.west), Coordinates(lat: $0.bounds.north, lng: $0.bounds.east)] }
        guard !corners.isEmpty else { return }
        map.fit(corners, maxZoom: 16)
    }
}
