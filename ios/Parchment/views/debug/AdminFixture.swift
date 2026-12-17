#if DEBUG
import Foundation
import ParchmentKit

/// A signed-in admin with users, roles, permissions, integrations and API keys, for 11c's screenshots and checks.
/// Debug only; no request is made, and writes change only this fixture.
actor AdminFixture: AdminService, IntegrationsService, AccessTokenService {
    static let shared = AdminFixture()

    nonisolated static let me = User(id: "u-me", email: "robin@parchment.example", firstName: "Robin", lastName: "Park",
                                     alias: "robin", picture: nil)

    nonisolated static let permissionList: [AdminPermission] = [
        ("users:read", "View all users"), ("users:create", "Invite new user"), ("users:update", "Edit users"),
        ("users:delete", "Delete users"), ("roles:read", "Read user roles"), ("roles:create", "Create roles"),
        ("roles:write", "Edit roles"), ("roles:delete", "Delete roles"), ("permissions:read", "Read user permissions"),
        ("integrations:read:user", "Read User Integrations"), ("integrations:write:user", "Write User Integrations"),
        ("integrations:read:system", "Read System Integrations"), ("integrations:write:system", "Write System Integrations"),
        ("layers:read", "View map layers"), ("premium:navigation", "Premium navigation"), ("premium:ask", "Ask"),
        ("library:read", "View library"), ("library:write", "Manage library"), ("location:sharing", "Location sharing"),
        ("access-tokens:unlimited", "Unlimited API keys"),
    ].map { AdminPermission(id: $0.0, name: $0.1) }

    nonisolated static var allPermissions: Set<String> { Set(permissionList.map(\.id)) }

    /// The repository's `server/`, whose logos the simulator can read straight off the Mac.
    nonisolated static let iconBase = URL(filePath: #filePath).deletingLastPathComponent()
        .appending(path: "../../../../server/", directoryHint: .isDirectory).standardized

    private var roleList: [Role] = [
        Role(id: "user", name: "User", description: "A free user that can browse the map", isDefault: true),
        Role(id: "premium", name: "Premium", description: "A paying subscriber with access to all premium features", isDefault: true),
        Role(id: "alpha", name: "Alpha tester", description: "Early access to features in testing", isDefault: true),
        Role(id: "admin", name: "Administrator", description: "Full access to every part of the app", isDefault: true),
        Role(id: "beta-testers", name: "Beta testers", description: "Try new features before release", isDefault: false),
    ]

    private var rolePermissions: [String: [String]] = [
        "user": ["layers:read", "library:read", "library:write"],
        "premium": ["layers:read", "library:read", "library:write", "premium:navigation", "premium:ask"],
        "alpha": ["layers:read", "library:read", "library:write", "users:create"],
        "beta-testers": ["premium:navigation", "location:sharing"],
    ]

    private var userList = AdminFixture.makeUsers()

    nonisolated private static func makeUsers() -> [AdminUser] {
        let names = [("Robin", "Park"), ("Maya", "Chen"), ("Jonah", "Reyes"), ("Priya", "Patel"), ("Sam", "Okafor"),
                     ("Lee", "Morgan"), ("Ines", "García"), ("Tomás", "Silva"), ("Hana", "Kim"), ("Owen", "Brooks"),
                     ("Zara", "Ali"), ("Felix", "Wagner"), ("Nora", "Lind"), ("Ravi", "Shah"), ("Ella", "Fischer"),
                     ("Kofi", "Mensah"), ("Lucía", "Ruiz"), ("Aiko", "Sato"), ("Mateo", "Rossi"), ("Grace", "Hall"),
                     ("Yusuf", "Demir"), ("Anya", "Ivanova"), ("Theo", "Dubois"), ("Mira", "Novak"), ("Caleb", "Price"),
                     ("Sofia", "Costa"), ("Arjun", "Rao"), ("Leah", "Cohen")]
        var users = names.enumerated().map { index, name in
            AdminUser(id: index == 0 ? "u-me" : "u-\(index)", email: "\(name.0.lowercased().folding(options: .diacriticInsensitive, locale: nil))@parchment.example",
                      firstName: name.0, lastName: name.1, alias: nil, picture: nil,
                      createdAt: "2026-0\(1 + index % 9)-1\(index % 9)T12:00:00.000Z",
                      onboardingCompletedAt: index % 7 == 6 ? nil : "2026-01-02T12:00:00.000Z",
                      sessionCount: index % 4,
                      roles: index == 0 ? [RoleRef(id: "admin", name: "Administrator")]
                          : index % 5 == 0 ? [RoleRef(id: "premium", name: "Premium"), RoleRef(id: "beta-testers", name: "Beta testers")]
                          : [RoleRef(id: "user", name: "User")])
        }
        users.append(AdminUser(id: "u-invited", email: "new.person@example.com", firstName: nil, lastName: nil, alias: nil, picture: nil,
                               createdAt: "2026-12-01T12:00:00.000Z", onboardingCompletedAt: nil, sessionCount: 0, roles: []))
        return users
    }

    nonisolated static let definitions: [IntegrationDefinition] = [
        definition("barrelman", "Barrelman", "#7C3AED", [.system], ["search", "autocomplete", "geocoding", "routing"], "barrelmanSchema"),
        definition("dawarich", "Dawarich", "#0EA5E9", [.user], ["locationHistory"], "dawarichSchema", schemes: ["user-e2ee"]),
        definition("esri", "Esri", "#2563EB", [.system], ["mapLayer"], "esriSchema", paid: true, cloud: true, icon: "esri"),
        definition("google-maps", "Google Maps", "#16A34A", [.system], ["search", "placeInfo", "reviews"], "googleMapsSchema", paid: true, cloud: true, icon: "googlemaps"),
        definition("graphhopper", "GraphHopper", "#65A30D", [.system], ["routing"], "graphhopperSchema", icon: "openstreetmap"),
        definition("mapillary", "Mapillary", "#059669", [.system], ["streetView"], "mapillarySchema", cloud: true, icon: "mapillary"),
        definition("openrouter", "OpenRouter", "#475569", [.user, .system], ["languageModel"], "openrouterSchema", paid: true, cloud: true),
        definition("openstreetmap-account", "OpenStreetMap", "#7EBC6F", [.user], ["mapLayer"], "openstreetmapOAuthSchema", auth: "oauth2", icon: "openstreetmap"),
        definition("openweathermap", "OpenWeatherMap", "#EA580C", [.system], ["weather"], "apiKeySchema", cloud: true),
        definition("transitland", "Transitland", "#DB2777", [.system], ["transitRouting"], "transitlandSchema", cloud: true),
        definition("wikipedia", "Wikipedia", "#525252", [.system], ["placeInfo"], "wikipediaSchema", cloud: true, icon: "wikipedia"),
    ]

    private var records: [ConfiguredIntegration] = [
        record("r-barrelman", "barrelman", nil, ["search": true, "autocomplete": true, "geocoding": true, "routing": true], "2026-12-08T10:00:00.000Z",
               config: ["host": "https://api.barrelman.dev"]),
        record("r-google", "google-maps", nil, ["search": false, "placeInfo": false, "reviews": false], "2026-11-02T10:00:00.000Z",
               config: ["apiKey": "fixture-key"]),
        record("r-transitland", "transitland", nil, ["transitRouting": true], "2026-12-09T10:00:00.000Z", config: ["apiKey": "fixture-key"]),
        record("r-weather", "openweathermap", nil, ["weather": true], "2026-10-12T10:00:00.000Z", config: ["apiKey": "fixture-key"]),
        record("r-osm", "openstreetmap-account", "u-me", ["mapLayer": true], "2026-12-03T10:00:00.000Z",
               config: ["osmDisplayName": "robinmaps"]),
        record("r-openrouter", "openrouter", "u-me", ["languageModel": true], "2026-12-05T10:00:00.000Z", config: ["apiKey": "fixture-key"]),
    ]

    nonisolated static let degraded: Set<String> = ["transitland"]

    private var tokens: [AccessTokenSummary] = [
        AccessTokenSummary(id: "t1", kind: .personal, name: "Home dashboard", scopes: ["places:read", "weather:read"], hint: "pk_3f9a",
                           unlimited: false, createdAt: "2026-09-01T12:00:00.000Z", lastUsedAt: "2026-12-10T08:00:00.000Z",
                           expiresAt: "2027-03-01T12:00:00.000Z"),
        AccessTokenSummary(id: "t2", kind: .personal, name: "Trip planner script", scopes: ["trips:read", "library:read", "library:write"],
                           hint: "pk_81bc", unlimited: true, createdAt: "2026-11-20T12:00:00.000Z", lastUsedAt: nil, expiresAt: nil),
        AccessTokenSummary(id: "t3", kind: .oauth, name: "Claude", scopes: ["places:read", "trips:read", "library:read"], hint: "oa_c1",
                           unlimited: false, createdAt: "2026-12-01T12:00:00.000Z", lastUsedAt: "2026-12-09T18:00:00.000Z", expiresAt: nil),
    ]

    nonisolated private static func definition(_ id: String, _ name: String, _ color: String, _ scope: [IntegrationScope], _ capabilities: [String],
                                   _ schema: String, paid: Bool = false, cloud: Bool = false, auth: String? = nil,
                                   schemes: [String]? = nil, icon: String? = nil) -> IntegrationDefinition {
        IntegrationDefinition(id: id, name: name, color: color, icon: icon, paid: paid, cloud: cloud, scope: scope, capabilities: capabilities,
                              configSchema: schema, authType: auth, supportedSchemes: schemes)
    }

    nonisolated private static func record(_ id: String, _ integrationId: String, _ userId: String?, _ capabilities: [String: Bool], _ updated: String,
                               config: [String: String]) -> ConfiguredIntegration {
        ConfiguredIntegration(integrationId: integrationId, config: config.mapValues { .string($0) }, scheme: "server-key",
                              capabilities: capabilities.sorted { $0.key < $1.key }.map { .init(id: $0.key, active: $0.value) },
                              id: id, userId: userId, updatedAt: updated)
    }

    // MARK: AdminService

    func users(page: Int, limit: Int) async throws -> AdminUserPage {
        let start = (page - 1) * limit
        let slice = start < userList.count ? Array(userList[start..<min(start + limit, userList.count)]) : []
        return AdminUserPage(data: slice, total: userList.count, page: page, limit: limit)
    }

    func user(_ id: String) async throws -> AdminUserDetail {
        guard let user = userList.first(where: { $0.id == id }) else { throw ApiError.status(404, message: nil) }
        let roles = user.roles.compactMap { ref in roleList.first { $0.id == ref.id } }
        let ids = roles.contains { $0.id == "admin" } ? Self.permissionList.map(\.id) : Array(Set(roles.flatMap { rolePermissions[$0.id] ?? [] }))
        return AdminUserDetail(id: user.id, email: user.email, firstName: user.firstName, lastName: user.lastName, alias: user.alias,
                               picture: nil, createdAt: user.createdAt,
                               roles: roles.map { .init(id: $0.id, name: $0.name, description: $0.description) },
                               permissions: Self.permissionList.filter { ids.contains($0.id) }, sessionCount: user.sessionCount)
    }

    func invite(email: String, roles: [String]) async throws {
        userList.append(AdminUser(id: "u-\(UUID().uuidString.prefix(6))", email: email, firstName: nil, lastName: nil, alias: nil,
                                  picture: nil, createdAt: ISODate.format(.now), onboardingCompletedAt: nil, sessionCount: 0,
                                  roles: roleRefs(roles)))
    }

    func updateUser(_ id: String, _ update: AdminUserUpdate) async throws {
        guard let index = userList.firstIndex(where: { $0.id == id }) else { throw ApiError.status(404, message: nil) }
        userList[index].firstName = update.firstName
        userList[index].lastName = update.lastName
        userList[index].email = update.email
        userList[index].roles = roleRefs(update.roles)
    }

    func deleteUser(_ id: String) async throws { userList.removeAll { $0.id == id } }
    func roles() async throws -> [Role] { roleList }

    func role(_ id: String) async throws -> RoleRecord {
        guard let role = roleList.first(where: { $0.id == id }) else { throw ApiError.status(404, message: nil) }
        let ids = id == "admin" ? Self.permissionList.map(\.id) : rolePermissions[id] ?? []
        let users = userList.filter { $0.roles.contains { $0.id == id } }
            .map { AdminUserSummary(id: $0.id, firstName: $0.firstName, lastName: $0.lastName, email: $0.email, picture: nil) }
        return RoleRecord(id: role.id, name: role.name, description: role.description, isDefault: role.isDefault,
                          permissions: Self.permissionList.filter { ids.contains($0.id) }, users: users)
    }

    func createRole(_ role: NewRole) async throws {
        guard !roleList.contains(where: { $0.id == role.id }) else { throw ApiError.status(409, message: nil) }
        roleList.append(Role(id: role.id, name: role.name, description: role.description, isDefault: false))
        rolePermissions[role.id] = role.permissions
    }

    func updateRole(_ id: String, name: String, description: String) async throws {
        guard let index = roleList.firstIndex(where: { $0.id == id }) else { return }
        roleList[index].name = name
        roleList[index].description = description
    }

    func deleteRole(_ id: String) async throws {
        roleList.removeAll { $0.id == id }
        for index in userList.indices { userList[index].roles.removeAll { $0.id == id } }
    }

    func setRolePermissions(_ id: String, _ permissions: [String]) async throws { rolePermissions[id] = permissions }
    func permissions() async throws -> [AdminPermission] { Self.permissionList }

    func permission(_ id: String) async throws -> PermissionRecord {
        guard let permission = Self.permissionList.first(where: { $0.id == id }) else { throw ApiError.status(404, message: nil) }
        let roles = roleList.filter { $0.id == "admin" || (rolePermissions[$0.id] ?? []).contains(id) }
        return PermissionRecord(id: permission.id, name: permission.name, roles: roles.map { RoleRef(id: $0.id, name: $0.name) })
    }

    private func roleRefs(_ ids: [String]) -> [RoleRef] {
        ids.compactMap { id in roleList.first { $0.id == id }.map { RoleRef(id: $0.id, name: $0.name) } }
    }

    // MARK: IntegrationsService

    func available() async throws -> [IntegrationDefinition] { Self.definitions }
    func configured() async throws -> [ConfiguredIntegration] { records }

    func detail(_ id: String) async throws -> ConfiguredIntegration {
        guard let record = records.first(where: { $0.id == id }) else { throw ApiError.status(404, message: nil) }
        return record
    }

    func create(_ request: IntegrationCreate) async throws -> ConfiguredIntegration {
        let made = Self.record("r-\(request.integrationId)", request.integrationId, request.scope == .system ? nil : "u-me",
                               Dictionary(uniqueKeysWithValues: request.capabilities.map { ($0.id, $0.active ?? false) }),
                               ISODate.format(.now), config: request.config)
        records.append(made)
        return made
    }

    func update(_ id: String, config: [String: String]?, capabilities: [ConfiguredIntegration.Capability]) async throws {
        guard let index = records.firstIndex(where: { $0.id == id }) else { return }
        if let config { records[index].config = config.mapValues { .string($0) } }
        records[index].capabilities = capabilities
        records[index].updatedAt = ISODate.format(.now)
    }

    func delete(_ id: String) async throws { records.removeAll { $0.id == id } }
    func dependents(_ id: String) async throws -> [IntegrationDependent] { [] }

    func test(_ integrationId: String, config: [String: String]) async throws -> IntegrationTestResult {
        try await Task.sleep(for: .milliseconds(600))
        return config.values.contains("fail") ? IntegrationTestResult(success: false, message: nil) : IntegrationTestResult(success: true)
    }

    func openRouterModels() async throws -> [LanguageModelOption] {
        [
            LanguageModelOption(id: "meta/muse-ember-1.1", name: "Muse Ember 1.1", provider: "Meta", inputPrice: 0.07, outputPrice: 0.35),
            LanguageModelOption(id: "anthropic/claude-haiku-5.5", name: "Claude Haiku 5.5", provider: "Anthropic", inputPrice: 1, outputPrice: 5),
            LanguageModelOption(id: "google/gemini-4-flash", name: "Gemini 4 Flash", provider: "Google", inputPrice: 0.3, outputPrice: 2.5),
            LanguageModelOption(id: "openrouter/auto", name: "Auto Router", inputPrice: 0, outputPrice: 0),
        ]
    }

    // MARK: AccessTokenService

    func list() async throws -> [AccessTokenSummary] { tokens }

    func create(_ request: AccessTokenCreate) async throws -> AccessTokenSummary {
        var token = AccessTokenSummary(id: UUID().uuidString, kind: .personal, name: request.name, scopes: request.scopes, hint: "pk_new",
                                       unlimited: request.unlimited, createdAt: ISODate.format(.now), lastUsedAt: nil,
                                       expiresAt: request.expiresInDays.map { ISODate.format(.now.addingTimeInterval(Double($0) * 86_400)) })
        tokens.append(token)
        token.secret = "pk_new_7d1e94b0c2a64f5e9b3a1c8d2f6e0a47"
        return token
    }

    func revoke(_ id: String) async throws { tokens.removeAll { $0.id == id } }
}
#endif
