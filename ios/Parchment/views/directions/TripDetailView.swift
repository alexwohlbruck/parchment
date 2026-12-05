import SwiftUI

struct TripDetailView: View {
    let route: AppRoute

    var body: some View {
        PlaceholderPage(route: route)
            .navigationTitle(String(localized: "library.entities.trips.title.singular").capitalizedFirst)
    }
}
