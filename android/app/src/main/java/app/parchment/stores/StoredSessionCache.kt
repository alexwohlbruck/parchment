package app.parchment.stores

import androidx.datastore.preferences.core.stringPreferencesKey
import app.parchment.services.auth.SessionCache
import app.parchment.types.User
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer

/** [SessionCache] in device prefs under the web's keys, suffixed `:<server>` as iOS keys them. */
class StoredSessionCache(private val storage: PreferenceStorage) : SessionCache {
    override fun user(server: String): User? =
        storage.read(key(USER, server))?.let { runCatching { storedJson.decodeFromString(User.serializer(), it) }.getOrNull() }

    override fun permissions(server: String): Set<String>? =
        storage.read(key(PERMISSIONS, server))?.let { runCatching { storedJson.decodeFromString(PERMISSION_LIST, it) }.getOrNull()?.toSet() }

    override fun saveUser(server: String, user: User) = storage.set(key(USER, server), storedJson.encodeToString(User.serializer(), user))

    override fun savePermissions(server: String, permissions: Set<String>) =
        storage.set(key(PERMISSIONS, server), storedJson.encodeToString(PERMISSION_LIST, permissions.sorted()))

    override fun clear(server: String) = storage.update { prefs ->
        listOf(USER, PERMISSIONS, SUBSCRIPTION, ROLES).forEach { prefs.remove(key(it, server)) }
    }

    private fun key(name: String, server: String) = stringPreferencesKey("$name:$server")

    private companion object {
        const val USER = "parchment-user"
        const val PERMISSIONS = "parchment-permissions"
        const val SUBSCRIPTION = "parchment-subscription"
        const val ROLES = "parchment-roles"
        val PERMISSION_LIST = ListSerializer(String.serializer())
    }
}
