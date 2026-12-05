package app.parchment

import android.content.Context
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.datastore.preferences.preferencesDataStore
import app.parchment.lib.AppInfo
import app.parchment.lib.api.ApiClient
import app.parchment.services.system.HealthService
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
    val api = ApiClient(AppInfo.defaultServer.url)
    val healthService = HealthService(api)

    val themeStore = ThemeStore(storage)
    val serverStore = ServerStore(storage, api, healthService, AppInfo.defaultServer.url)
}

val LocalAppContainer = staticCompositionLocalOf<AppContainer> {
    error("AppContainer is provided by MainActivity")
}
