import Foundation
@testable import Parchment
@testable import ParchmentKit
import Testing

struct SettingsSearchTests {
    private static let index = """
    [
      { "pageId": "account", "sections": [
        { "id": "user", "titleKey": "settings.account.user.title", "keywords": ["name", "email", "profile", "avatar"] },
        { "id": "identity", "titleKey": "friends.identity.title", "keywords": ["federation"] },
        { "id": "passkeys", "titleKey": "settings.account.passkeys.title", "keywords": ["webauthn", "biometric", "security key"] }
      ] },
      { "pageId": "behavior", "sections": [
        { "id": "units", "titleKey": "settings.behavior.units.title", "keywords": ["metric", "imperial"] },
        { "id": "battery-saver", "titleKey": "settings.behavior.batterySaver.title", "keywords": ["battery"] }
      ] },
      { "pageId": "navigation", "sections": [
        { "id": "voice", "titleKey": "guidance.settings.voiceTitle", "keywords": ["voice", "speech"] }
      ] },
      { "pageId": "appearance", "sections": [
        { "id": "app-theme", "titleKey": "settings.appearance.appTheme.title", "keywords": ["dark mode"], "items": [
          { "titleKey": "settings.appearance.appTheme.radius.title" },
          { "titleKey": "settings.appearance.appTheme.theme.title" }
        ] },
        { "id": "configuration", "titleKey": "settings.mapSettings.configuration.title", "items": [
          { "titleKey": "settings.mapSettings.configuration.3dObjects" },
          { "titleKey": "settings.mapSettings.configuration.3dTerrain" }
        ] }
      ] },
      { "pageId": "users", "admin": true, "permissions": { "any": ["users:read", "roles:read"] }, "sections": [
        { "id": "roles", "titleKey": "settings.users.roles.title" }
      ] }
    ]
    """

    private static let english = [
        "settings.account.title": "Account", "settings.behavior.title": "Behavior", "settings.navigation.title": "Navigation",
        "settings.appearance.title": "Appearance", "settings.users.title": "Users",
        "settings.account.user.title": "User", "friends.identity.title": "Identity", "settings.account.passkeys.title": "Passkeys",
        "settings.behavior.units.title": "Units", "settings.behavior.batterySaver.title": "Battery saver",
        "guidance.settings.voiceTitle": "Voice", "settings.appearance.appTheme.title": "App theme",
        "settings.appearance.appTheme.radius.title": "Radius", "settings.appearance.appTheme.theme.title": "Theme",
        "settings.mapSettings.configuration.title": "Map configuration",
        "settings.mapSettings.configuration.3dObjects": "3D trees and street furniture",
        "settings.mapSettings.configuration.3dTerrain": "3D terrain", "settings.users.roles.title": "Roles",
    ]

    private func entries(granted: Set<String> = []) throws -> [SettingsSearchEntry] {
        let pages = try JSONDecoder().decode([SettingsIndexPage].self, from: Data(Self.index.utf8))
        return SettingsSearch.entries(pages, granted: granted, translate: { Self.english[$0] })
    }

    private func titles(_ query: String, granted: Set<String> = []) throws -> [String] {
        SettingsSearch.search(query, in: try entries(granted: granted)).map(\.title)
    }

    @Test func onlyShippedSectionsAndRenderedItemsAreSearchable() throws {
        let all = try entries(granted: ["users:read"])
        #expect(all.map(\.title) == ["User", "Identity", "Passkeys", "Units", "Battery saver", "Voice", "App theme", "Theme", "Map configuration",
                                     "3D trees and street furniture", "3D terrain", "Roles"])
        #expect(try titles("voice") == ["Voice"])
        #expect(try titles("radius").isEmpty)
        #expect(try titles("battery") == ["Battery saver"])
    }

    @Test func pagesNeedTheirPermission() throws {
        let pages = try JSONDecoder().decode([SettingsIndexPage].self, from: Data(Self.index.utf8))
        let users = try #require(pages.last?.permissions)
        #expect(!users.allows([]))
        #expect(users.allows(["roles:read"]))
        #expect(try titles("roles").isEmpty)
        let roles = try #require(SettingsSearch.search("roles", in: try entries(granted: ["roles:read"])).first)
        #expect(RouteParser.route(from: roles.path) == .roles)
    }

    @Test func itemsOpenTheirSectionWithPageAndSectionAsSubtitle() throws {
        let terrain = try #require(SettingsSearch.search("terrain", in: try entries()).first)
        #expect(terrain.title == "3D terrain")
        #expect(terrain.subtitle == "Appearance · Map configuration")
        #expect(terrain.path == "/settings/appearance#configuration")
        let passkeys = try #require(SettingsSearch.search("passkey", in: try entries()).first)
        #expect(passkeys.subtitle == "Account")
        #expect(RouteParser.route(from: passkeys.path) == .passkeys)
    }

    @Test func ranksPrefixThenWordThenContainsThenKeywordsThenLetters() throws {
        #expect(try titles("theme") == ["Theme", "App theme"])
        #expect(try titles("terrain") == ["3D terrain"])
        #expect(try titles("metric") == ["Passkeys", "Units"])
        #expect(try titles("dark mode") == ["App theme"])
        #expect(try titles("trrain") == ["3D terrain"])
    }

    @Test func ignoresCaseAndDiacritics() throws {
        #expect(try titles("PÁSSKEY") == ["Passkeys"])
    }

    @Test func showsAtMostTwelve() {
        let many = (0..<20).map { SettingsSearchEntry(pageId: "p", sectionId: "s", title: "Item \($0)", subtitle: "", haystack: "item \($0)") }
        #expect(SettingsSearch.search("item", in: many).count == 12)
    }

    @Test func theExportedIndexAnswersTheAcceptanceChecks() throws {
        let pages = BasemapStyleService.shared.settingsIndex()
        try #require(!pages.isEmpty)
        let entries = SettingsSearch.entries(pages, granted: [], translate: { Localized.string($0) })
        func search(_ query: String) -> [SettingsSearchEntry] { SettingsSearch.search(query, in: entries) }

        let terrain = try #require(search("terrain").first)
        #expect(terrain.title == "3D terrain")
        #expect(terrain.subtitle == "Appearance · Map configuration")
        #expect(RouteParser.route(from: terrain.path) == .appearance(section: "configuration"))
        #expect(RouteParser.route(from: try #require(search("passkey").first).path) == .passkeys)
        #expect(search("metric").contains { $0.title == "Units" })
        let voice = try #require(search("voice").first { $0.pageId == "navigation" })
        #expect(RouteParser.route(from: voice.path) == .navigationSettings(section: "voice"))
        let history = try #require(search("history").first { $0.pageId == "ask" })
        #expect(RouteParser.route(from: history.path) == .askSettings(section: "ask-history"))
        #expect(search("radius").isEmpty)
        #expect(search("roles").isEmpty)
        #expect(entries.allSatisfy { !$0.title.contains(".") || $0.title.first?.isNumber == true })
    }
}
