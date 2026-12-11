import SwiftUI

struct DeveloperPage: View {
    let route: AppRoute

    var body: some View {
        PlaceholderPage(route: route)
            .navigationTitle("settings.developer.title")
    }
}
