import ParchmentKit
import SwiftUI

/// Collections as guides (31o): the user's own, then those friends share, each opening its places.
struct CollectionsView: View {
    @State private var contexts = WatchContextStore.shared
    @State private var link = PhoneLink.shared
    @State private var keys = WatchKeysStore.shared

    var body: some View {
        List {
            ForEach(contexts.collections) { collection in
                NavigationLink(value: WatchPage.collection(collection.id)) {
                    VStack(alignment: .leading) {
                        Text(verbatim: collection.name)
                            .lineLimit(2)
                        Text(verbatim: detail(collection))
                            .font(.footnote)
                            .foregroundStyle(.secondary)
                            .lineLimit(1)
                    }
                }
                .accessibilityElement(children: .combine)
            }
            if !link.isReachable, !keys.hasKeys {
                Text(t("watch.companion.private"))
                    .foregroundStyle(.secondary)
            }
        }
        .navigationTitle(t("watch.home.collections"))
    }

    private func detail(_ collection: WatchCollection) -> String {
        if let friend = collection.sharedBy { return t("library.entities.collections.sharedBy", ["name": friend]) }
        return t("watch.collections.places", ["count": collection.places.count], count: collection.places.count)
    }
}

/// One collection: its places as pins on a map, then as a list; a place opens its page.
struct CollectionView: View {
    let id: String
    @State private var contexts = WatchContextStore.shared

    var body: some View {
        List {
            if let collection = contexts.collections.first(where: { $0.id == id }) {
                Section {
                    MapPreview(Self.target(collection), size: MapPreview.rowSize)
                        .aspectRatio(MapPreview.aspectRatio, contentMode: .fit)
                }
                ForEach(collection.places) { place in
                    NavigationLink(value: WatchPage.place(WatchPlaceRef(place))) {
                        VStack(alignment: .leading) {
                            Text(verbatim: place.name)
                                .lineLimit(2)
                            if let subtitle = place.subtitle {
                                Text(verbatim: subtitle)
                                    .font(.footnote)
                                    .foregroundStyle(.secondary)
                                    .lineLimit(1)
                            }
                        }
                    }
                    .accessibilityElement(children: .combine)
                }
            }
        }
        .navigationTitle(Text(verbatim: contexts.collections.first { $0.id == id }?.name ?? ""))
    }

    static func target(_ collection: WatchCollection) -> WatchMapTarget {
        WatchMapTarget(overlays: MapOverlays(pins: collection.places.map {
            MapPin.place($0.name, at: $0.coordinates, path: $0.path)
        }))
    }
}
