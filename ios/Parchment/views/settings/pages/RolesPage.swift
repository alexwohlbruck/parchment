import SwiftUI

struct RolesPage: View {
    let route: AppRoute

    var body: some View {
        PlaceholderPage(route: route)
            .navigationTitle("settings.users.roles.title")
    }
}
