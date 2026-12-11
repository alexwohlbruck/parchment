import SwiftUI

struct RoleDetail: View {
    let route: AppRoute

    var body: some View {
        PlaceholderPage(route: route)
            .navigationTitle("settings.role-detail.title")
    }
}
