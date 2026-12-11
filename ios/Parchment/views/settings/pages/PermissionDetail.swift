import SwiftUI

struct PermissionDetail: View {
    let route: AppRoute

    var body: some View {
        PlaceholderPage(route: route)
            .navigationTitle("settings.users.permissions.title")
    }
}
