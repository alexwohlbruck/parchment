import ParchmentKit
import SwiftUI

/// Every saved place in the phone's order (31b), with travel times for the first few.
struct SavedPlacesView: View {
    @State private var contexts = WatchContextStore.shared
    @State private var times = TravelTimesStore.shared

    var body: some View {
        List {
            if let context = contexts.context {
                ForEach(context.favourites) { place in
                    PlaceRow(place: place, time: times.time(for: place, in: context, now: .now))
                }
            }
        }
        .navigationTitle(t("map.features.saved"))
    }
}
