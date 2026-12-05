package app.parchment

import android.content.Context
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.datastore.preferences.preferencesDataStore
import app.parchment.lib.AppInfo
import app.parchment.lib.api.ApiClient
import app.parchment.lib.platform.DeviceStore
import app.parchment.lib.platform.KeystoreCipher
import app.parchment.lib.platform.SharedPreferencesStorage
import app.parchment.services.auth.AuthService
import app.parchment.services.auth.PasskeyService
import app.parchment.services.system.HealthService
import app.parchment.stores.AuthStore
import app.parchment.stores.PreferenceStorage
import app.parchment.stores.ServerStore
import app.parchment.stores.ThemeStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

private val Context.preferences by preferencesDataStore(name = "preferences")

class AppContainer(context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val storage = PreferenceStorage(context.preferences, scope)
    private val deviceStore = DeviceStore(
        SharedPreferencesStorage(context.getSharedPreferences("sessions", Context.MODE_PRIVATE)),
        KeystoreCipher(),
    )
    val api = ApiClient(AppInfo.defaultServer.url, deviceStore::token)
    val healthService = HealthService(api)
    val authService = AuthService(api, PasskeyService())

    val themeStore = ThemeStore(storage)
    val serverStore = ServerStore(storage, api, healthService, AppInfo.defaultServer.url, AppInfo.presetServers.map { it.url })
    val authStore = AuthStore(storage, serverStore, deviceStore, authService, api)
}

val LocalAppContainer = staticCompositionLocalOf<AppContainer> {
    error("AppContainer is provided by MainActivity")
}
