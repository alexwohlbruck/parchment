package app.parchment.types

import kotlinx.serialization.Serializable

// Mirror `server/src/controllers/user/user.schemas.ts`. Dates arrive as ISO strings.

@Serializable
data class Role(val id: String, val name: String, val description: String = "", val isDefault: Boolean = false)

@Serializable
data class RoleRef(val id: String, val name: String)

@Serializable
data class AdminPermission(val id: String, val name: String)

/** One row of `GET /users`. */
@Serializable
data class AdminUser(
    val id: String,
    val email: String,
    val firstName: String? = null,
    val lastName: String? = null,
    val alias: String? = null,
    val picture: String? = null,
    val createdAt: String? = null,
    val onboardingCompletedAt: String? = null,
    val sessionCount: Int = 0,
    val roles: List<RoleRef> = emptyList(),
) {
    val fullName: String get() = fullName(firstName, lastName)
}

@Serializable
data class AdminUserPage(val data: List<AdminUser>, val total: Int, val page: Int, val limit: Int)

@Serializable
data class RoleSummary(val id: String, val name: String, val description: String = "")

/** `GET /users/:id`. */
@Serializable
data class AdminUserDetail(
    val id: String,
    val email: String,
    val firstName: String? = null,
    val lastName: String? = null,
    val alias: String? = null,
    val picture: String? = null,
    val createdAt: String? = null,
    val roles: List<RoleSummary> = emptyList(),
    val permissions: List<AdminPermission> = emptyList(),
    val sessionCount: Int = 0,
) {
    val fullName: String get() = fullName(firstName, lastName)
}

@Serializable
data class AdminUserSummary(
    val id: String,
    val firstName: String? = null,
    val lastName: String? = null,
    val email: String,
    val picture: String? = null,
) {
    val fullName: String get() = fullName(firstName, lastName)
}

/** `GET /users/roles/:id`. */
@Serializable
data class RoleRecord(
    val id: String,
    val name: String,
    val description: String = "",
    val isDefault: Boolean = false,
    val permissions: List<AdminPermission> = emptyList(),
    val users: List<AdminUserSummary> = emptyList(),
) {
    val role: Role get() = Role(id, name, description, isDefault)
}

/** `GET /users/permissions/:id`. */
@Serializable
data class PermissionRecord(val id: String, val name: String, val roles: List<RoleRef> = emptyList())

@Serializable
data class AdminUserUpdate(val firstName: String, val lastName: String, val email: String, val roles: List<String>)

@Serializable
data class NewRole(val id: String, val name: String, val description: String, val permissions: List<String>)

/** `fullName` on the web: the names that are set, joined. */
fun fullName(first: String?, last: String?): String =
    listOfNotNull(first, last).map { it.trim() }.filter { it.isNotEmpty() }.joinToString(" ")
