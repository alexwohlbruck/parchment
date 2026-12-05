import SwiftUI

struct IntegrationsPage: View {
    let route: AppRoute

    var body: some View {
        PlaceholderPage(route: route)
            .navigationTitle("settings.integrations.title")
    }
}
