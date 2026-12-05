import SwiftUI

struct NavigationPage: View {
    let route: AppRoute

    var body: some View {
        PlaceholderPage(route: route)
            .navigationTitle("settings.navigation.title")
    }
}
