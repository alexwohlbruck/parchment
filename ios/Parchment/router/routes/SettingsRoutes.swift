import SwiftUI

/// The page each settings route renders, as `settings-routes.ts` names its components.
struct SettingsRouteView: View {
    let route: AppRoute

    var body: some View {
        page.environment(\.settingsIconColor, SettingsIndex.page(id: pageId)?.color ?? .gray)
    }

    private var pageId: String {
        switch route {
        case .account, .passkeys, .sessions: "account"
        case .behavior: "behavior"
        case .appearance: "appearance"
        default: ""
        }
    }

    @ViewBuilder
    private var page: some View {
        switch route {
        case .account(let section): AccountPage(section: section)
        case .passkeys: PasskeysPage()
        case .sessions: SessionsPage()
        case .behavior(let section): BehaviorPage(section: section)
        case .appearance(let section): AppearancePage(section: section)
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
