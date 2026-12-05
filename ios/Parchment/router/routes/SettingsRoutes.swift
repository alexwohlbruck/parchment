import SwiftUI

/// The page each settings route renders, as `settings-routes.ts` names its components.
struct SettingsRouteView: View {
    let route: AppRoute

    var body: some View {
        switch route {
        case .account: AccountPage()
        case .passkeys: PasskeysPage()
        case .behavior: BehaviorPage(route: route)
        case .appearance: AppearancePage()
        case .navigationSettings: NavigationPage(route: route)
        case .askSettings: AskPage(route: route)
        case .connections: ConnectionsPage(route: route)
        case .users: UsersPage(route: route)
        case .userDetail: UserDetail(route: route)
        case .roles: RolesPage(route: route)
        case .roleDetail: RoleDetail(route: route)
        case .permissionsPage: PermissionsPage(route: route)
        case .permissionDetail: PermissionDetail(route: route)
        case .integrations: IntegrationsPage(route: route)
        case .systemIntegrations: SystemIntegrationsPage(route: route)
        case .developer: DeveloperPage(route: route)
        default: EmptyView()
        }
    }
}
