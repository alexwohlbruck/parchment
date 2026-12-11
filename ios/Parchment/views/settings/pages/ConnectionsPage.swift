import SwiftUI

struct ConnectionsPage: View {
    let route: AppRoute

    var body: some View {
        PlaceholderPage(route: route)
            .navigationTitle("settings.connections.title")
    }
}
