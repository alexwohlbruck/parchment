import SwiftUI

struct TransitRouteDetailView: View {
    let route: AppRoute

    var body: some View {
        PlaceholderPage(route: route)
            .navigationTitle("directions.tripTypes.transit")
    }
}
