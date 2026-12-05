import SwiftUI

struct RouteDetailView: View {
    let route: AppRoute

    var body: some View {
        PlaceholderPage(route: route)
            .navigationTitle(String(localized: "library.entities.routes.title.singular").capitalizedFirst)
    }
}
