import SwiftUI

/// Users & Roles: the users list, and the way to Roles and Permissions.
struct UsersPage: View {
    let route: AppRoute

    var body: some View {
        Form {
            Section {
                NavigationLink("settings.users.roles.title", value: AppRoute.roles)
                NavigationLink("settings.users.permissions.title", value: AppRoute.permissionsPage)
            }

            Section("settings.users.users.title") {
                ComingSoon(details: route.debugParams)
            }
        }
        .navigationTitle("settings.users.title")
    }
}
