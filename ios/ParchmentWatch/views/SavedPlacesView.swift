import ParchmentKit
import SwiftUI

/// Every saved place (31b), with travel times for the first few. Places in encrypted collections need the phone or 31m's keys.
struct SavedPlacesView: View {
    @State private var contexts = WatchContextStore.shared
    @State private var times = TravelTimesStore.shared
    @State private var link = PhoneLink.shared
    @State private var keys = WatchKeysStore.shared

    var body: some View {
        List {
            if let context = contexts.context {
                ForEach(context.favourites) { place in
                    PlaceRow(place: place, time: times.time(for: place, in: context, now: .now))
                }
            }
            if !link.isReachable, !keys.hasKeys {
                Text(t("watch.companion.private"))
                    .foregroundStyle(.secondary)
            }
        }
        .navigationTitle(t("map.features.saved"))
    }
}
