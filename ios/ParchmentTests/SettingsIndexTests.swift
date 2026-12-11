import Testing
@testable import Parchment

struct SettingsIndexTests {
    @Test func withoutPermissionsThereIsOneUntitledGroup() {
        let groups = SettingsIndex.groups(granted: [], pages: SettingsIndex.pages.filter { $0.route != .developer })
        #expect(groups.count == 1)
        #expect(groups[0].titleKey == nil)
        #expect(groups[0].pages.map(\.route) == [.account(), .behavior(), .navigationSettings(), .askSettings(), .connections(), .appearance()])
    }

    @Test func adminPagesNeedTheirPermission() {
        let groups = SettingsIndex.groups(granted: ["roles:read", "integrations:write:system", "integrations:read:user"])
        #expect(groups.map(\.titleKey) == ["settings.groups.personal", "settings.groups.admin"])
        #expect(groups[0].pages.last?.route == .integrations())
        #expect(Array(groups[1].pages.map(\.route).prefix(2)) == [.systemIntegrations, .users])

        let usersOnly = SettingsIndex.groups(granted: ["users:read"], pages: SettingsIndex.pages.filter { $0.route != .developer })
        #expect(usersOnly[1].pages.map(\.route) == [.users])
    }

    @Test func subtitleListsTheFirstSectionsUnlessItRepeatsTheTitle() {
        #expect(SettingsIndex.subtitle(sections: ["User", "Identity", "Encryption keys", "Sessions"], pageTitle: "Account") == "User · Identity · Encryption keys")
        #expect(SettingsIndex.subtitle(sections: ["Integrations"], pageTitle: "Integrations") == nil)
        #expect(SettingsIndex.subtitle(sections: [], pageTitle: "Behavior") == nil)
    }

    @Test func ruleChecksAllOrAny() {
        #expect(PermissionRule.all([.usersRead, .rolesRead]).allows(["users:read", "roles:read"]))
        #expect(!PermissionRule.all([.usersRead, .rolesRead]).allows(["users:read"]))
        #expect(PermissionRule.any([.usersRead, .rolesRead]).allows(["roles:read"]))
        #expect(!PermissionRule.any([.usersRead]).allows([]))
    }
}
