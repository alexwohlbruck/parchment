import SwiftUI

/// A page in the Settings list, as the web's `settings-index.ts`.
struct SettingsPageDef: Equatable {
    let id: String
    let route: AppRoute
    let titleKey: String
    let systemImage: String
    /// A system colour, as iOS Settings tints its icon tiles; each keeps the web page's hue family.
    let color: Color
    var admin = false
    var permissions: PermissionRule?
    /// The page's section titles, for the row's subtitle.
    var sectionKeys: [String] = []
}

struct SettingsGroup: Equatable {
    /// Nil when there is only one group, since "Personal" means nothing without the contrast.
    let titleKey: String?
    let pages: [SettingsPageDef]
}

enum SettingsIndex {
    static let pages: [SettingsPageDef] = {
        var pages = [
            // The subscription section is left out until billing comes to the apps.
            SettingsPageDef(id: "account", route: .account(), titleKey: "settings.account.title", systemImage: "person", color: .blue,
                            sectionKeys: ["settings.account.user.title", "friends.identity.title", "friends.security.title"]),
            SettingsPageDef(id: "behavior", route: .behavior(), titleKey: "settings.behavior.title", systemImage: "gearshape", color: .gray,
                            sectionKeys: ["settings.behavior.language.title", "settings.behavior.mapBehavior.title", "settings.mapSettings.location.title"]),
            SettingsPageDef(id: "navigation", route: .navigationSettings(), titleKey: "settings.navigation.title", systemImage: "point.topleft.down.to.point.bottomright.curvepath", color: .green,
                            sectionKeys: ["settings.navigation.modes.title", "settings.navigation.tripPreference.title", "settings.navigation.routing.title"]),
            SettingsPageDef(id: "ask", route: .askSettings, titleKey: "settings.ask.title", systemImage: "questionmark.bubble", color: .purple,
                            sectionKeys: ["settings.ask.title", "settings.ask.data.title", "settings.ask.history.title"]),
            SettingsPageDef(id: "connections", route: .connections, titleKey: "settings.connections.title", systemImage: "cable.connector", color: .blue,
                            sectionKeys: ["settings.connections.assistants.title", "settings.auth.tokens.title", "settings.connections.developers.title"]),
            SettingsPageDef(id: "appearance", route: .appearance(), titleKey: "settings.appearance.title", systemImage: "paintbrush", color: .pink,
                            sectionKeys: ["settings.appearance.appTheme.title", "settings.mapSettings.configuration.title", "settings.mapSettings.controls.title"]),
            SettingsPageDef(id: "integrations", route: .integrations, titleKey: "settings.integrations.title", systemImage: "square.grid.2x2", color: .orange,
                            permissions: .only(.integrationsReadUser), sectionKeys: ["settings.integrations.title"]),
            SettingsPageDef(id: "system-integrations", route: .systemIntegrations, titleKey: "settings.system-integrations.title", systemImage: "server.rack", color: .orange,
                            admin: true, permissions: .any([.integrationsReadSystem, .integrationsWriteSystem]),
                            sectionKeys: ["settings.system-integrations.title"]),
            SettingsPageDef(id: "users", route: .users, titleKey: "settings.users.title", systemImage: "person.2", color: .blue,
                            admin: true, permissions: .any([.usersRead, .rolesRead, .permissionsRead]),
                            sectionKeys: ["settings.users.users.title", "settings.users.roles.title", "settings.users.permissions.title"]),
        ]
        #if DEBUG
        pages.append(SettingsPageDef(id: "developer", route: .developer, titleKey: "settings.developer.title", systemImage: "chevron.left.forwardslash.chevron.right", color: .indigo,
                                     admin: true, sectionKeys: ["settings.developer.gpxSimulator.title", "settings.developer.impersonation.title", "settings.developer.buildingShading.title"]))
        #endif
        return pages
    }()

    static func page(id: String) -> SettingsPageDef? {
        pages.first { $0.id == id }
    }

    /// The pages the user may open, with admin pages under their own heading, as `pageGroups` on the web.
    static func groups(granted: Set<String>, pages: [SettingsPageDef] = pages) -> [SettingsGroup] {
        let allowed = pages.filter { $0.permissions?.allows(granted) ?? true }
        let personal = allowed.filter { !$0.admin }
        let admin = allowed.filter(\.admin)
        if admin.isEmpty { return [SettingsGroup(titleKey: nil, pages: personal)] }
        return [
            SettingsGroup(titleKey: "settings.groups.personal", pages: personal),
            SettingsGroup(titleKey: "settings.groups.admin", pages: admin),
        ]
    }

    /// The first few section names, or nil when the only one repeats the page title, as `subtitleFor` on the web.
    static func subtitle(sections: [String], pageTitle: String) -> String? {
        if sections.isEmpty || (sections.count == 1 && sections[0] == pageTitle) { return nil }
        return sections.prefix(3).joined(separator: " · ")
    }
}
