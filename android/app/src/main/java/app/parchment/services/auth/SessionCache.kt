package app.parchment.services.auth

import app.parchment.types.User

/** The per-server session cache in device prefs, so the signed-in shell paints offline. */
interface SessionCache {
    fun user(server: String): User?
    fun permissions(server: String): Set<String>?
    fun saveUser(server: String, user: User)
    fun savePermissions(server: String, permissions: Set<String>)

    /** `parchment-user`, `-permissions`, `-subscription` and `-roles` for [server]. */
    fun clear(server: String)
}
