package app.parchment.services.user

import app.parchment.lib.api.ApiClient
import app.parchment.lib.api.segment
import app.parchment.types.AdminPermission
import app.parchment.types.AdminUserDetail
import app.parchment.types.AdminUserPage
import app.parchment.types.AdminUserUpdate
import app.parchment.types.NewRole
import app.parchment.types.PermissionRecord
import app.parchment.types.Role
import app.parchment.types.RoleRecord
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** The admin routes under `/users`, as the web's `user.service.ts`. */
interface AdminService {
    suspend fun users(page: Int, limit: Int): AdminUserPage
    suspend fun user(id: String): AdminUserDetail
    suspend fun invite(email: String, roles: List<String>)
    suspend fun updateUser(id: String, update: AdminUserUpdate)
    suspend fun deleteUser(id: String)
    suspend fun roles(): List<Role>
    suspend fun role(id: String): RoleRecord
    suspend fun createRole(role: NewRole)
    suspend fun updateRole(id: String, name: String, description: String)
    suspend fun deleteRole(id: String)
    suspend fun setRolePermissions(id: String, permissions: List<String>)
    suspend fun permissions(): List<AdminPermission>
    suspend fun permission(id: String): PermissionRecord
}

class LiveAdminService(private val api: ApiClient) : AdminService {
    override suspend fun users(page: Int, limit: Int): AdminUserPage = api.get("users?page=$page&limit=$limit")
    override suspend fun user(id: String): AdminUserDetail = api.get("users/${segment(id)}")

    override suspend fun invite(email: String, roles: List<String>) {
        api.send("POST", "users", buildJsonObject { put("email", email); put("roles", JsonArray(roles.map(::JsonPrimitive))) }.toString())
    }

    override suspend fun updateUser(id: String, update: AdminUserUpdate) {
        api.send("PATCH", "users/${segment(id)}", json.encodeToString(AdminUserUpdate.serializer(), update))
    }

    override suspend fun deleteUser(id: String) {
        api.send("DELETE", "users/${segment(id)}")
    }

    override suspend fun roles(): List<Role> = api.get("users/roles")
    override suspend fun role(id: String): RoleRecord = api.get("users/roles/${segment(id)}")

    override suspend fun createRole(role: NewRole) {
        api.send("POST", "users/roles", json.encodeToString(NewRole.serializer(), role))
    }

    override suspend fun updateRole(id: String, name: String, description: String) {
        api.send("PATCH", "users/roles/${segment(id)}", buildJsonObject { put("name", name); put("description", description) }.toString())
    }

    override suspend fun deleteRole(id: String) {
        api.send("DELETE", "users/roles/${segment(id)}")
    }

    override suspend fun setRolePermissions(id: String, permissions: List<String>) {
        api.send("PUT", "users/roles/${segment(id)}/permissions", buildJsonObject { put("permissions", JsonArray(permissions.map(::JsonPrimitive))) }.toString())
    }

    override suspend fun permissions(): List<AdminPermission> = api.get("users/permissions")
    override suspend fun permission(id: String): PermissionRecord = api.get("users/permissions/${segment(id)}")

    private companion object {
        val json = Json { encodeDefaults = true }
    }
}
