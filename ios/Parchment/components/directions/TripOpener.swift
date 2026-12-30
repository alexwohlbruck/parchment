import Foundation
import ParchmentKit

/// `useOpenTrip`: pushes a trip's page, then stores the trip so its link can be shared.
enum TripOpener {
    static func open(_ trip: TripOption, store: DirectionsStore = .shared, router: Router = .shared) {
        let url = store.query
        var query = DirectionsQuery(url: url, sig: trip.signature)
        let page = AppRoute.trip(id: trip.id, query: query)
        router.push(page)
        Task {
            guard let token = await store.snapshot(trip, query: url) else { return }
            query.pt = token
            router.setQuery(query, for: page)
        }
    }
}
