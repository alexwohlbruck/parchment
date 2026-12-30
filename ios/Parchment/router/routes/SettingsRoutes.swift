import SwiftUI

/// The page each settings route renders, as `settings-routes.ts` names its components.
struct SettingsRouteView: View {
    let route: AppRoute

    var body: some View {
        page
    }

    @ViewBuilder
    private var page: some View {
        switch route {
        case .account(let section): AccountPage(section: section)
        case .passkeys: PasskeysPage()
        case .sessions: SessionsPage()
        case .behavior(let section): BehaviorPage(section: section)
        case .appearance(let section): AppearancePage(section: section)
        case .satelliteImagery: SatelliteImageryPage()
        case .navigationSettings(let section): NavigationPage(section: section)
        case .askSettings(let section): AskPage(section: section)
        case .connections(let section): ConnectionsPage(section: section)
        case .users: UsersPage()
        case .userDetail(let id): UserDetail(id: id)
        case .roles: RolesPage()
        case .roleDetail(let id): RoleDetail(id: id)
        case .permissionsPage: PermissionsPage()
        case .permissionDetail(let id): PermissionDetail(id: id)
        case .reports: ReportsPage()
        case .integrations(let capability, let focus): IntegrationCatalogView(scope: .user, capability: capability, focus: focus)
        case .systemIntegrations: IntegrationCatalogView(scope: .system)
        #if DEBUG
        case .developer: DeveloperPage()
        #endif
        default: EmptyView()
        }
    }
}
