import SwiftUI

struct RouteBuilderView: View {
    let route: AppRoute

    var body: some View {
        PlaceholderPage(route: route)
            .navigationTitle(route == .routeBuilder ? "library.actions.newRoute" : "general.edit")
    }
}
