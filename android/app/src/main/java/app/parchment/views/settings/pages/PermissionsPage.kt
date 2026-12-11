package app.parchment.views.settings.pages

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import app.parchment.LocalAppContainer
import app.parchment.components.admin.MonoText
import app.parchment.components.settings.Refresh
import app.parchment.components.settings.SettingsChevron
import app.parchment.components.settings.SettingsPage
import app.parchment.components.settings.SettingsRow
import app.parchment.components.settings.SettingsSection
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.router.Route
import app.parchment.types.AdminPermission
import kotlinx.coroutines.launch

/** Permissions, as `PermissionTable.vue`: every permission, each opening the roles that grant it. */
@Composable
fun PermissionsPage(onNavigate: (Route) -> Unit, onBack: () -> Unit) {
    val container = LocalAppContainer.current
    val t = rememberTranslate()
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var permissions by remember { mutableStateOf<List<AdminPermission>?>(null) }
    var refreshing by remember { mutableStateOf(false) }

    suspend fun load() {
        permissions = runCatching { container.adminService.permissions() }.getOrNull() ?: permissions
        if (permissions == null) snackbar.showSnackbar(t("auth.server.status.unreachable"))
    }

    LaunchedEffect(Unit) { load() }

    SettingsPage(
        t("settings.users.permissions.title"), onBack,
        refresh = Refresh(refreshing) { scope.launch { refreshing = true; load(); refreshing = false } },
        snackbarHostState = snackbar,
    ) {
        item {
            SettingsSection(
                permissions?.map { permission ->
                    SettingsRow(permission.name, caption = { MonoText(permission.id) }, trailing = { SettingsChevron() },
                        onClick = { onNavigate(Route.PermissionDetail(permission.id)) })
                } ?: listOf(SettingsRow(headline = "", loading = true)),
            )
        }
    }
}
