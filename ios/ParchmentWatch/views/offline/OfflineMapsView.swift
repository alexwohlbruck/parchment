import ParchmentKit
import SwiftUI

/// Offline maps (31l): each saved area with its size and state, swipe to delete, and the storage used. An area opens
/// the map framed on it.
struct OfflineMapsView: View {
    @State private var store = OfflineAreasStore.shared

    var body: some View {
        List {
            Section {
                if store.areas.isEmpty {
                    Text(t("watch.offline.none"))
                        .foregroundStyle(.secondary)
                }
                ForEach(store.areas) { area in
                    NavigationLink(value: WatchPage.map(.area(area.bounds))) {
                        VStack(alignment: .leading) {
                            Text(verbatim: area.name)
                                .lineLimit(2)
                            Text(verbatim: store.status(area))
                                .font(.footnote)
                                .foregroundStyle(.secondary)
                        }
                    }
                    .accessibilityElement(children: .combine)
                    .swipeActions {
                        Button(role: .destructive) {
                            store.delete(area.id)
                        } label: {
                            Label(t("general.delete"), systemImage: "trash")
                        }
                    }
                }
            } footer: {
                if !store.areas.isEmpty {
                    Text(verbatim: OfflineAreaText.storage(store.usedBytes))
                }
            }
        }
        .navigationTitle(t("watch.offline.title"))
        .task {
            store.updateCharging()
            OfflineDownloads.shared.run()
        }
    }
}
