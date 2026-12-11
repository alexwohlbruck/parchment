import Foundation

/// The backends the settings pages use: the server, or in a debug build with `--admin-fixture`, fixture data.
enum SettingsBackends {
    static var admin: AdminService {
        #if DEBUG
        if LaunchOptions.adminFixture { return AdminFixture.shared }
        #endif
        return LiveAdminService()
    }

    static var integrations: IntegrationsService {
        #if DEBUG
        if LaunchOptions.adminFixture { return AdminFixture.shared }
        #endif
        return LiveIntegrationsService()
    }

    static var tokens: AccessTokenService {
        #if DEBUG
        if LaunchOptions.adminFixture { return AdminFixture.shared }
        #endif
        return LiveAccessTokenService()
    }
}
