package app.parchment.views.debug

import app.parchment.AppContainer
import app.parchment.lib.api.ApiException
import app.parchment.lib.integrations.LanguageModelOption
import app.parchment.lib.layers.ConfiguredIntegration
import app.parchment.lib.layers.IntegrationCapability
import app.parchment.services.auth.AccessTokenCreate
import app.parchment.services.auth.AccessTokenService
import app.parchment.services.integrations.IntegrationCreate
import app.parchment.services.integrations.IntegrationsService
import app.parchment.services.user.AdminService
import app.parchment.types.AccessTokenSummary
import app.parchment.types.AdminPermission
import app.parchment.types.AdminUser
import app.parchment.types.AdminUserDetail
import app.parchment.types.AdminUserPage
import app.parchment.types.AdminUserSummary
import app.parchment.types.AdminUserUpdate
import app.parchment.types.IntegrationDefinition
import app.parchment.types.IntegrationDependent
import app.parchment.types.IntegrationScope
import app.parchment.types.IntegrationTestResult
import app.parchment.types.NewRole
import app.parchment.types.PermissionRecord
import app.parchment.types.Role
import app.parchment.types.RoleRecord
import app.parchment.types.RoleRef
import app.parchment.types.RoleSummary
import app.parchment.types.User
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * `--ez admin-fixture true`: a signed-in admin with users, roles, permissions, integrations and API keys, for 11c's
 * screenshots and checks. No request is made, and writes change only this fixture.
 */
class AdminFixture private constructor() : AdminService, IntegrationsService, AccessTokenService {
    companion object {
        val me = User("u-me", "robin@parchment.example", "Robin", "Park", alias = "robin")

        val permissionList = listOf(
            "users:read" to "View all users", "users:create" to "Invite new user", "users:update" to "Edit users",
            "users:delete" to "Delete users", "roles:read" to "Read user roles", "roles:create" to "Create roles",
            "roles:write" to "Edit roles", "roles:delete" to "Delete roles", "permissions:read" to "Read user permissions",
            "integrations:read:user" to "Read User Integrations", "integrations:write:user" to "Write User Integrations",
            "integrations:read:system" to "Read System Integrations", "integrations:write:system" to "Write System Integrations",
            "layers:read" to "View map layers", "premium:navigation" to "Premium navigation", "premium:ask" to "Ask",
            "library:read" to "View library", "library:write" to "Manage library", "location:sharing" to "Location sharing",
            "access-tokens:unlimited" to "Unlimited API keys",
        ).map { AdminPermission(it.first, it.second) }

        val degraded = setOf("transitland")

        fun install(container: AppContainer) {
            val fixture = AdminFixture()
            container.adminService = fixture
            container.integrationsService = fixture
            container.accessTokenService = fixture
            container.authStore.useFixture(me, permissionList.map { it.id }.toSet())
            degraded.forEach(container.integrationsStore::markDegraded)
            IntegrationDefinition.iconBase = { "file:///android_asset/integration-icons/$it.png" }
        }

        private fun definition(
            id: String, name: String, color: String, scope: List<IntegrationScope>, capabilities: List<String>, schema: String,
            paid: Boolean = false, cloud: Boolean = false, auth: String? = null, schemes: List<String>? = null, icon: String? = null,
        ) = IntegrationDefinition(id, name, color, icon, paid, cloud, scope, capabilities, schema, auth, schemes)

        private fun record(id: String, integrationId: String, userId: String?, capabilities: Map<String, Boolean>, updated: String, config: Map<String, String>) =
            ConfiguredIntegration(
                integrationId = integrationId, config = JsonObject(config.mapValues { JsonPrimitive(it.value) }), scheme = "server-key",
                capabilities = capabilities.entries.sortedBy { it.key }.map { IntegrationCapability(it.key, it.value) },
                id = id, userId = userId, updatedAt = updated,
            )
    }

    private val roleList = mutableListOf(
        Role("user", "User", "A free user that can browse the map", true),
        Role("premium", "Premium", "A paying subscriber with access to all premium features", true),
        Role("alpha", "Alpha tester", "Early access to features in testing", true),
        Role("admin", "Administrator", "Full access to every part of the app", true),
        Role("beta-testers", "Beta testers", "Try new features before release", false),
    )

    private val rolePermissions = mutableMapOf(
        "user" to listOf("layers:read", "library:read", "library:write"),
        "premium" to listOf("layers:read", "library:read", "library:write", "premium:navigation", "premium:ask"),
        "alpha" to listOf("layers:read", "library:read", "library:write", "users:create"),
        "beta-testers" to listOf("premium:navigation", "location:sharing"),
    )

    private val userList: MutableList<AdminUser> = run {
        val names = listOf(
            "Robin" to "Park", "Maya" to "Chen", "Jonah" to "Reyes", "Priya" to "Patel", "Sam" to "Okafor", "Lee" to "Morgan",
            "Ines" to "García", "Tomás" to "Silva", "Hana" to "Kim", "Owen" to "Brooks", "Zara" to "Ali", "Felix" to "Wagner",
            "Nora" to "Lind", "Ravi" to "Shah", "Ella" to "Fischer", "Kofi" to "Mensah", "Lucía" to "Ruiz", "Aiko" to "Sato",
            "Mateo" to "Rossi", "Grace" to "Hall", "Yusuf" to "Demir", "Anya" to "Ivanova", "Theo" to "Dubois", "Mira" to "Novak",
            "Caleb" to "Price", "Sofia" to "Costa", "Arjun" to "Rao", "Leah" to "Cohen",
        )
        val users = names.mapIndexed { index, (first, last) ->
            AdminUser(
                id = if (index == 0) "u-me" else "u-$index",
                email = "${java.text.Normalizer.normalize(first.lowercase(), java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}"), "")}@parchment.example",
                firstName = first, lastName = last,
                createdAt = "2026-0${1 + index % 9}-1${index % 9}T12:00:00.000Z",
                onboardingCompletedAt = if (index % 7 == 6) null else "2026-01-02T12:00:00.000Z",
                sessionCount = index % 4,
                roles = when {
                    index == 0 -> listOf(RoleRef("admin", "Administrator"))
                    index % 5 == 0 -> listOf(RoleRef("premium", "Premium"), RoleRef("beta-testers", "Beta testers"))
                    else -> listOf(RoleRef("user", "User"))
                },
            )
        }
        (users + AdminUser("u-invited", "new.person@example.com", createdAt = "2026-12-01T12:00:00.000Z")).toMutableList()
    }

    private val definitions = listOf(
        definition("barrelman", "Barrelman", "#7C3AED", listOf(IntegrationScope.SYSTEM), listOf("search", "autocomplete", "geocoding", "routing"), "barrelmanSchema"),
        definition("dawarich", "Dawarich", "#0EA5E9", listOf(IntegrationScope.USER), listOf("locationHistory"), "dawarichSchema", schemes = listOf("user-e2ee")),
        definition("esri", "Esri", "#2563EB", listOf(IntegrationScope.SYSTEM), listOf("mapLayer"), "esriSchema", paid = true, cloud = true, icon = "esri"),
        definition("google-maps", "Google Maps", "#16A34A", listOf(IntegrationScope.SYSTEM), listOf("search", "placeInfo", "reviews"), "googleMapsSchema", paid = true, cloud = true, icon = "googlemaps"),
        definition("graphhopper", "GraphHopper", "#65A30D", listOf(IntegrationScope.SYSTEM), listOf("routing"), "graphhopperSchema", icon = "openstreetmap"),
        definition("mapillary", "Mapillary", "#059669", listOf(IntegrationScope.SYSTEM), listOf("streetView"), "mapillarySchema", cloud = true, icon = "mapillary"),
        definition("openrouter", "OpenRouter", "#475569", listOf(IntegrationScope.USER, IntegrationScope.SYSTEM), listOf("languageModel"), "openrouterSchema", paid = true, cloud = true),
        definition("openstreetmap-account", "OpenStreetMap", "#7EBC6F", listOf(IntegrationScope.USER), listOf("mapLayer"), "openstreetmapOAuthSchema", auth = "oauth2", icon = "openstreetmap"),
        definition("openweathermap", "OpenWeatherMap", "#EA580C", listOf(IntegrationScope.SYSTEM), listOf("weather"), "apiKeySchema", cloud = true),
        definition("transitland", "Transitland", "#DB2777", listOf(IntegrationScope.SYSTEM), listOf("transitRouting"), "transitlandSchema", cloud = true),
        definition("wikipedia", "Wikipedia", "#525252", listOf(IntegrationScope.SYSTEM), listOf("placeInfo"), "wikipediaSchema", cloud = true, icon = "wikipedia"),
    )

    private val records = mutableListOf(
        record("r-barrelman", "barrelman", null, mapOf("search" to true, "autocomplete" to true, "geocoding" to true, "routing" to true), "2026-12-08T10:00:00.000Z", mapOf("host" to "https://api.barrelman.dev")),
        record("r-google", "google-maps", null, mapOf("search" to false, "placeInfo" to false, "reviews" to false), "2026-11-02T10:00:00.000Z", mapOf("apiKey" to "fixture-key")),
        record("r-transitland", "transitland", null, mapOf("transitRouting" to true), "2026-12-09T10:00:00.000Z", mapOf("apiKey" to "fixture-key")),
        record("r-weather", "openweathermap", null, mapOf("weather" to true), "2026-10-12T10:00:00.000Z", mapOf("apiKey" to "fixture-key")),
        record("r-osm", "openstreetmap-account", "u-me", mapOf("mapLayer" to true), "2026-12-03T10:00:00.000Z", mapOf("osmDisplayName" to "robinmaps")),
        record("r-openrouter", "openrouter", "u-me", mapOf("languageModel" to true), "2026-12-05T10:00:00.000Z", mapOf("apiKey" to "fixture-key")),
    )

    private val tokens = mutableListOf(
        AccessTokenSummary("t1", AccessTokenSummary.Kind.PERSONAL, "Home dashboard", listOf("places:read", "weather:read"), "pk_3f9a", false,
            "2026-09-01T12:00:00.000Z", "2026-12-10T08:00:00.000Z", "2027-03-01T12:00:00.000Z"),
        AccessTokenSummary("t2", AccessTokenSummary.Kind.PERSONAL, "Trip planner script", listOf("trips:read", "library:read", "library:write"), "pk_81bc", true,
            "2026-11-20T12:00:00.000Z"),
        AccessTokenSummary("t3", AccessTokenSummary.Kind.OAUTH, "Claude", listOf("places:read", "trips:read", "library:read"), "oa_c1", false,
            "2026-12-01T12:00:00.000Z", "2026-12-09T18:00:00.000Z"),
    )

    private fun notFound(): Nothing = throw ApiException(404)
    private fun refs(ids: List<String>) = ids.mapNotNull { id -> roleList.find { it.id == id }?.let { RoleRef(it.id, it.name) } }

    override suspend fun users(page: Int, limit: Int): AdminUserPage =
        AdminUserPage(userList.drop((page - 1) * limit).take(limit), userList.size, page, limit)

    override suspend fun user(id: String): AdminUserDetail {
        val user = userList.find { it.id == id } ?: notFound()
        val roles = user.roles.mapNotNull { ref -> roleList.find { it.id == ref.id } }
        val ids = if (roles.any { it.id == "admin" }) permissionList.map { it.id } else roles.flatMap { rolePermissions[it.id].orEmpty() }.distinct()
        return AdminUserDetail(
            user.id, user.email, user.firstName, user.lastName, user.alias, null, user.createdAt,
            roles.map { RoleSummary(it.id, it.name, it.description) }, permissionList.filter { it.id in ids }, user.sessionCount,
        )
    }

    override suspend fun invite(email: String, roles: List<String>) {
        userList += AdminUser("u-${userList.size + 1}", email, createdAt = Instant.now().toString(), roles = refs(roles))
    }

    override suspend fun updateUser(id: String, update: AdminUserUpdate) {
        val index = userList.indexOfFirst { it.id == id }.takeIf { it >= 0 } ?: notFound()
        userList[index] = userList[index].copy(firstName = update.firstName, lastName = update.lastName, email = update.email, roles = refs(update.roles))
    }

    override suspend fun deleteUser(id: String) {
        userList.removeAll { it.id == id }
    }

    override suspend fun roles(): List<Role> = roleList.toList()

    override suspend fun role(id: String): RoleRecord {
        val role = roleList.find { it.id == id } ?: notFound()
        val ids = if (id == "admin") permissionList.map { it.id } else rolePermissions[id].orEmpty()
        val users = userList.filter { user -> user.roles.any { it.id == id } }.map { AdminUserSummary(it.id, it.firstName, it.lastName, it.email) }
        return RoleRecord(role.id, role.name, role.description, role.isDefault, permissionList.filter { it.id in ids }, users)
    }

    override suspend fun createRole(role: NewRole) {
        if (roleList.any { it.id == role.id }) throw ApiException(409)
        roleList += Role(role.id, role.name, role.description, false)
        rolePermissions[role.id] = role.permissions
    }

    override suspend fun updateRole(id: String, name: String, description: String) {
        val index = roleList.indexOfFirst { it.id == id }.takeIf { it >= 0 } ?: return
        roleList[index] = roleList[index].copy(name = name, description = description)
    }

    override suspend fun deleteRole(id: String) {
        roleList.removeAll { it.id == id }
        userList.replaceAll { user -> user.copy(roles = user.roles.filter { it.id != id }) }
    }

    override suspend fun setRolePermissions(id: String, permissions: List<String>) {
        rolePermissions[id] = permissions
    }

    override suspend fun permissions(): List<AdminPermission> = permissionList

    override suspend fun permission(id: String): PermissionRecord {
        val permission = permissionList.find { it.id == id } ?: notFound()
        val roles = roleList.filter { it.id == "admin" || id in rolePermissions[it.id].orEmpty() }
        return PermissionRecord(permission.id, permission.name, roles.map { RoleRef(it.id, it.name) })
    }

    override suspend fun available(): List<IntegrationDefinition> = definitions
    override suspend fun configured(): List<ConfiguredIntegration> = records.toList()
    override suspend fun detail(id: String): ConfiguredIntegration = records.find { it.id == id } ?: notFound()

    override suspend fun create(request: IntegrationCreate): ConfiguredIntegration =
        record("r-${request.integrationId}", request.integrationId, if (request.scope == IntegrationScope.SYSTEM) null else "u-me",
            request.capabilities.associate { it.id to (it.active == true) }, Instant.now().toString(), request.config).also { records += it }

    override suspend fun update(id: String, config: Map<String, String>?, capabilities: List<IntegrationCapability>) {
        val index = records.indexOfFirst { it.id == id }.takeIf { it >= 0 } ?: return
        val current = records[index]
        records[index] = current.copy(
            config = config?.let { JsonObject(it.mapValues { (_, value) -> JsonPrimitive(value) }) } ?: current.config,
            capabilities = capabilities, updatedAt = Instant.now().toString(),
        )
    }

    override suspend fun delete(id: String) {
        records.removeAll { it.id == id }
    }

    override suspend fun dependents(id: String): List<IntegrationDependent> = emptyList()

    override suspend fun test(integrationId: String, config: Map<String, String>): IntegrationTestResult {
        delay(600)
        return IntegrationTestResult(success = "fail" !in config.values)
    }

    override suspend fun openRouterModels(): List<LanguageModelOption> = listOf(
        LanguageModelOption("meta/muse-ember-1.1", "Muse Ember 1.1", "Meta", 0.07, 0.35),
        LanguageModelOption("anthropic/claude-haiku-5.5", "Claude Haiku 5.5", "Anthropic", 1.0, 5.0),
        LanguageModelOption("google/gemini-4-flash", "Gemini 4 Flash", "Google", 0.3, 2.5),
        LanguageModelOption("openrouter/auto", "Auto Router", null, 0.0, 0.0),
    )

    override suspend fun list(): List<AccessTokenSummary> = tokens.toList()

    override suspend fun create(request: AccessTokenCreate): AccessTokenSummary {
        val now = Instant.now()
        val token = AccessTokenSummary(
            "t${tokens.size + 1}", AccessTokenSummary.Kind.PERSONAL, request.name, request.scopes, "pk_new", request.unlimited, now.toString(),
            expiresAt = request.expiresInDays?.let { now.plus(it.toLong(), ChronoUnit.DAYS).toString() },
        )
        tokens += token
        return token.copy(secret = "pk_new_7d1e94b0c2a64f5e9b3a1c8d2f6e0a47")
    }

    override suspend fun revoke(id: String) {
        tokens.removeAll { it.id == id }
    }
}
