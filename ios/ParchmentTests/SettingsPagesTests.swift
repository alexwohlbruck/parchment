import Foundation
@testable import Parchment
@testable import ParchmentKit
import Testing

struct AdminAccessTests {
    @Test func adminRoutesNeedTheWebsPermissions() {
        #expect(!AdminAccess.allows(.users, granted: []))
        #expect(AdminAccess.allows(.users, granted: ["roles:read"]))
        #expect(!AdminAccess.allows(.userDetail(id: "u1"), granted: ["roles:read"]))
        #expect(AdminAccess.allows(.roleDetail(id: "r1"), granted: ["roles:read"]))
        #expect(!AdminAccess.allows(.permissionDetail(id: "p"), granted: ["roles:read"]))
        #expect(AdminAccess.allows(.systemIntegrations, granted: ["integrations:write:system"]))
        #expect(!AdminAccess.allows(.integrations(), granted: ["integrations:read:system"]))
        #expect(AdminAccess.allows(.connections(), granted: []))
    }

    @Test func nobodyDeletesThemselvesOrABuiltInRole() {
        let all: Set = ["users:delete", "roles:delete", "roles:write"]
        #expect(!AdminAccess.canDeleteUser("me", me: "me", granted: all))
        #expect(AdminAccess.canDeleteUser("u2", me: "me", granted: all))
        #expect(!AdminAccess.canDeleteUser("u2", me: "me", granted: []))
        let system = Role(id: "user", name: "User", description: "", isDefault: true)
        let custom = Role(id: "beta", name: "Beta", description: "", isDefault: false)
        #expect(!AdminAccess.canEdit(system, granted: all))
        #expect(!AdminAccess.canDelete(system, granted: all))
        #expect(AdminAccess.canEdit(custom, granted: all))
        #expect(!AdminAccess.canEdit(custom, granted: ["roles:delete"]))
    }

    @Test func invitersWithoutUpdateGrantOnlyUserAndTheirOwnRoles() {
        let roles = ["user", "alpha", "admin"].map { Role(id: $0, name: $0, description: "", isDefault: true) }
        #expect(AdminAccess.grantableRoles(roles, granted: ["users:update"], held: []).map(\.id) == ["user", "alpha", "admin"])
        #expect(AdminAccess.grantableRoles(roles, granted: ["users:create"], held: ["alpha"]).map(\.id) == ["user", "alpha"])
    }

    @Test func configuringAScopeNeedsItsWritePermission() {
        #expect(AdminAccess.canConfigure(.user, granted: ["integrations:write:user"]))
        #expect(!AdminAccess.canConfigure(.system, granted: ["integrations:write:user", "integrations:read:system"]))
    }
}

struct AdminFormsTests {
    @Test func roleIdsAreKebabCase() {
        #expect(AdminForms.roleId(from: "  Beta Testers! ") == "beta-testers")
        #expect(AdminForms.roleId(from: "Ops / On-call 2") == "ops-on-call-2")
        #expect(AdminForms.roleId(from: "!!!") == "")
    }

    @Test func aRoleNeedsANameWhoseIdIsFree() {
        #expect(AdminForms.isDuplicateRole(name: "Admin", existing: ["admin"]))
        #expect(!AdminForms.canCreateRole(name: "Admin", existing: ["admin"]))
        #expect(!AdminForms.canCreateRole(name: " ", existing: []))
        #expect(AdminForms.canCreateRole(name: "Beta testers", existing: ["admin"]))
    }

    @Test func userEditsNeedBothNamesAndAnEmail() {
        #expect(AdminForms.canSaveUser(firstName: "Ada", lastName: "King", email: "ada@example.com"))
        #expect(!AdminForms.canSaveUser(firstName: "Ada", lastName: " ", email: "ada@example.com"))
        #expect(!AdminForms.canSaveUser(firstName: "Ada", lastName: "King", email: "nope"))
        #expect(!AdminForms.isEmail("a b@example.com"))
        #expect(AdminForms.isEmail("a+b@mail.example.co"))
    }

    @Test func typeToConfirmMatchesExactly() {
        #expect(AdminForms.confirms(" delete-user ", "delete-user"))
        #expect(!AdminForms.confirms("Delete-user", "delete-user"))
    }

    @Test func togglingSendsTheWholeSet() {
        #expect(AdminForms.toggled(["a", "b"], "c", on: true) == ["a", "b", "c"])
        #expect(AdminForms.toggled(["a", "b"], "a", on: true) == ["a", "b"])
        #expect(AdminForms.toggled(["a", "b"], "a", on: false) == ["b"])
    }
}

struct IntegrationCatalogTests {
    private func definition(_ id: String, scope: [IntegrationScope] = [.system], capabilities: [String] = ["search"], paid: Bool = false,
                            schemes: [String]? = nil) -> IntegrationDefinition {
        IntegrationDefinition(id: id, name: id.capitalized, color: nil, paid: paid, cloud: false, scope: scope, capabilities: capabilities,
                              configSchema: "apiKeySchema", authType: nil, supportedSchemes: schemes)
    }

    private func record(_ integrationId: String, user: String? = nil, active: Bool = true, updated: String? = nil) -> ConfiguredIntegration {
        ConfiguredIntegration(integrationId: integrationId, config: nil, scheme: nil, capabilities: [.init(id: "search", active: active)],
                              id: "r-\(integrationId)-\(user ?? "sys")", userId: user, updatedAt: updated)
    }

    @Test func eachScopeGetsAnEntryUntilConfiguredThere() {
        let both = definition("openrouter", scope: [.user, .system])
        let entries = IntegrationCatalog.entries([both], records: [record("openrouter", user: "u1")])
        #expect(entries.map(\.scope) == [.user, .system])
        #expect(entries[0].record != nil)
        #expect(entries[1].record == nil)
    }

    @Test func statusFollowsTheRecordAndItsCapabilities() {
        let google = definition("google")
        #expect(IntegrationCatalog.status(IntegrationEntry(integration: google, scope: .system, record: nil), degraded: []) == .notConnected)
        let off = IntegrationEntry(integration: google, scope: .system, record: record("google", active: false))
        #expect(IntegrationCatalog.status(off, degraded: []) == .disabled)
        let on = IntegrationEntry(integration: google, scope: .system, record: record("google"))
        #expect(IntegrationCatalog.status(on, degraded: ["google"]) == .degraded)
        #expect(IntegrationCatalog.status(on, degraded: []) == .connected)
    }

    @Test func filtersCombineAndOneValuePerGroup() {
        let entries = IntegrationCatalog.entries(
            [definition("alpha", paid: true), definition("beta", capabilities: ["routing"]), definition("gamma", schemes: ["user-e2ee"])],
            records: [record("beta")])
        var filters = IntegrationFilters()
        filters.toggle(.cost, "free")
        filters.toggle(.cost, "paid")
        #expect(filters.cost == "paid")
        #expect(IntegrationCatalog.apply(filters, to: entries) { _ in "" }.map(\.integration.id) == ["alpha"])
        filters.toggle(.cost, "paid")
        #expect(filters.cost == nil)
        filters.toggle(.status, "connected")
        #expect(IntegrationCatalog.apply(filters, to: entries) { _ in "" }.map(\.integration.id) == ["beta"])
        filters.clear()
        filters.toggle(.encryption, "e2ee")
        #expect(IntegrationCatalog.apply(filters, to: entries) { _ in "" }.map(\.integration.id) == ["gamma"])
        filters.clear()
        filters.toggleCapability("routing")
        filters.toggleCapability("search")
        #expect(IntegrationCatalog.apply(filters, to: entries) { _ in "" }.isEmpty)
        #expect(filters.count == 2)
    }

    @Test func searchMatchesEveryWordIgnoringAccents() {
        let entries = IntegrationCatalog.entries([definition("dawarich"), definition("mapbox")], records: [])
        var filters = IntegrationFilters()
        filters.query = "DAWÁ history"
        let found = IntegrationCatalog.apply(filters, to: entries) { $0.id == "dawarich" ? "Private location history" : "" }
        #expect(found.map(\.integration.id) == ["dawarich"])
    }

    @Test func sortsByNameOrDateAndFlipsOnASecondPick() {
        let entries = IntegrationCatalog.entries(
            [definition("charlie"), definition("alpha"), definition("bravo")],
            records: [record("charlie", updated: "2026-12-09T00:00:00Z"), record("alpha", updated: "2026-12-01T00:00:00Z")])
        var filters = IntegrationFilters()
        #expect(IntegrationCatalog.apply(filters, to: entries) { _ in "" }.map(\.integration.id) == ["alpha", "bravo", "charlie"])
        filters.pickSort(.alphabetical)
        #expect(!filters.ascending)
        #expect(IntegrationCatalog.apply(filters, to: entries) { _ in "" }.map(\.integration.id) == ["charlie", "bravo", "alpha"])
        filters.pickSort(.dateModified)
        #expect(IntegrationCatalog.apply(filters, to: entries) { _ in "" }.map(\.integration.id) == ["charlie", "alpha", "bravo"])
        filters.pickSort(.popularity)
        #expect(IntegrationCatalog.apply(filters, to: entries) { _ in "" }.map(\.integration.id) == ["charlie", "alpha", "bravo"])
    }
}

struct IntegrationSchemasTests {
    @Test func requiredAndURLFieldsAreChecked() {
        #expect(IntegrationSchemas.errors("dawarichSchema", values: [:]) == ["url": .required, "apiToken": .required])
        #expect(IntegrationSchemas.errors("dawarichSchema", values: ["url": "not a url", "apiToken": "t"]) == ["url": .url])
        #expect(IntegrationSchemas.errors("dawarichSchema", values: ["url": "https://dawarich.example", "apiToken": "t"]).isEmpty)
        #expect(IntegrationSchemas.errors("liteapiSchema", values: ["apiKey": "k", "whitelabelUrl": "http://book.example"]) == ["whitelabelUrl": .https])
    }

    @Test func graphHopperNeedsAHostOrAKey() {
        #expect(IntegrationSchemas.errors("graphhopperSchema", values: [:]) == ["host": .hostOrKey])
        #expect(IntegrationSchemas.errors("graphhopperSchema", values: ["apiKey": "k"]).isEmpty)
    }

    @Test func osmsCustomServerShowsAndIsRequiredOnlyWhenCustom() {
        let production = IntegrationSchemas.defaults("openstreetmapSystemSchema", server: URL(string: "http://localhost:5000"))
        #expect(production["server"] == "production")
        #expect(production["redirectUri"] == "https://localhost:5000/integrations/osm/callback")
        #expect(!IntegrationSchemas.visibleFields("openstreetmapSystemSchema", values: production).contains { $0.key == "customServerUrl" })
        var custom = production
        custom["server"] = "custom"
        custom["clientId"] = "id"
        #expect(IntegrationSchemas.errors("openstreetmapSystemSchema", values: custom) == ["customServerUrl": .required])
    }

    @Test func payloadIsTrimmedWithoutEmptyOrHiddenFields() {
        let values = ["server": "production", "customServerUrl": "https://x.example", "clientId": " id ", "clientSecret": ""]
        #expect(IntegrationSchemas.payload("openstreetmapSystemSchema", values: values) == ["server": "production", "clientId": "id"])
    }
}

struct IntegrationFormTests {
    @Test func aNewIntegrationSavesOnlyAfterAPassingTest() {
        var form = IntegrationForm(schema: "dawarichSchema", values: [:], capabilities: ["locationHistory"], active: [:], isConfigured: false)
        #expect(!form.canSave)
        form.set("url", "https://dawarich.example")
        form.set("apiToken", "secret")
        #expect(form.isFieldValid)
        #expect(!form.canSave)
        #expect(form.capabilitiesLocked)
        form.tested(true)
        #expect(form.canSave)
        #expect(form.isEnabled)
        form.set("apiToken", "other")
        #expect(!form.canSave)
    }

    @Test func aConfiguredIntegrationSavesCapabilitiesWithoutATest() {
        var form = IntegrationForm(schema: "apiKeySchema", values: ["apiKey": "k"], capabilities: ["weather"], active: ["weather": true],
                                   isConfigured: true)
        #expect(form.canSave)
        #expect(!form.capabilitiesLocked)
        form.set(capability: "weather", false)
        #expect(form.canSave)
        form.set("apiKey", "new")
        #expect(!form.canSave)
        #expect(form.capabilitiesLocked)
        form.set("apiKey", "k")
        #expect(!form.hasChanges)
        #expect(form.canSave)
    }

    @Test func aFailedTestKeepsSaveOff() {
        var form = IntegrationForm(schema: "apiKeySchema", values: ["apiKey": "k"], capabilities: ["weather"], active: [:], isConfigured: false)
        form.tested(false)
        #expect(!form.canSave)
        #expect(!form.isEnabled)
    }
}

struct AccessTokenFormatTests {
    private let english: [String: String] = [
        "settings.auth.scopes.places:read.title": "Search places", "settings.auth.scopes.trips:read.title": "Plan trips",
        "settings.auth.tokens.neverUsed": "Never used", "settings.auth.tokens.neverExpires": "Never expires",
        "settings.auth.tokens.unlimited": "No rate limit",
    ]

    @Test func usageListsLimitScopesUseAndExpiry() {
        let token = AccessTokenSummary(id: "t", kind: .personal, name: "Script", scopes: ["places:read", "trips:read"], hint: "pk",
                                       unlimited: true, createdAt: "2026-12-01T00:00:00Z", lastUsedAt: nil, expiresAt: nil)
        let line = AccessTokenFormat.usage(token) { key, _ in english[key] ?? key }
        #expect(line == "No rate limit · Search places, Plan trips · Never used · Never expires")
    }

    @Test func aKeyNeedsANameAndAScope() {
        #expect(!AccessTokenFormat.canSubmit(name: "  ", scopes: ["places:read"]))
        #expect(!AccessTokenFormat.canSubmit(name: "Home", scopes: []))
        #expect(AccessTokenFormat.canSubmit(name: "Home", scopes: ["places:read"]))
    }

    @Test func neverExpiringIsSentAsNull() throws {
        let body = try JSONEncoder().encode(AccessTokenCreate(name: "Home", scopes: ["places:read"], expiresInDays: nil, unlimited: false))
        let json = try #require(try JSONSerialization.jsonObject(with: body) as? [String: Any])
        #expect(json["expiresInDays"] is NSNull)
        #expect(json["unlimited"] == nil)
    }
}

struct SettingsRoutesTests {
    @Test func usersSectionsOpenTheirPagesAndIntegrationsKeepTheirQuery() {
        #expect(RouteParser.route(from: "/settings/users#roles") == .roles)
        #expect(RouteParser.route(from: "/settings/users#permissions") == .permissionsPage)
        #expect(RouteParser.route(from: "/settings/integrations?capability=locationHistory") == .integrations(capability: "locationHistory"))
        #expect(RouteParser.route(from: "/settings/connections#access-tokens") == .connections(section: "access-tokens"))
    }
}
