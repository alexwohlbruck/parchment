package app.parchment.views.settings.pages

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.components.admin.MonoText
import app.parchment.components.admin.checklistRow
import app.parchment.components.settings.Refresh
import app.parchment.components.settings.SettingsPage
import app.parchment.components.settings.SettingsRow
import app.parchment.components.settings.SettingsSection
import app.parchment.lib.admin.AdminForms
import app.parchment.lib.api.ApiException
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.settings.AdminAccess
import app.parchment.router.Route
import app.parchment.types.PermissionRecord
import app.parchment.types.Role
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** One permission, as `PermissionDetail.vue`: every role, checked where it grants the permission, toggleable on custom roles. */
@Composable
fun PermissionDetail(id: String, onNavigate: (Route) -> Unit, onBack: () -> Unit) {
    val container = LocalAppContainer.current
    val t = rememberTranslate()
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val granted by container.authStore.permissions.collectAsStateWithLifecycle()
    var permission by remember { mutableStateOf<PermissionRecord?>(null) }
    var roles by remember { mutableStateOf<List<Role>>(emptyList()) }
    var notFound by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }

    suspend fun load() {
        try {
            permission = container.adminService.permission(id)
            roles = container.adminService.roles()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            notFound = (e as? ApiException)?.status == 404
            if (!notFound) snackbar.showSnackbar(t("auth.server.status.unreachable"))
        }
    }

    LaunchedEffect(id) { load() }

    val loaded = permission
    SettingsPage(
        loaded?.name ?: t("settings.permissions.title"), onBack,
        refresh = Refresh(refreshing) { scope.launch { refreshing = true; load(); refreshing = false } },
        snackbarHostState = snackbar,
    ) {
        when {
            notFound -> item { Text(t("settings.users.permissions.notFound"), Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            loaded == null -> item { SettingsSection(listOf(SettingsRow(headline = "", loading = true))) }
            else -> {
                item { SettingsSection(listOf(SettingsRow(t("settings.users.detail.id"), trailing = { MonoText(loaded.id) }))) }
                item {
                    val granting = loaded.roles.map { it.id }.toSet()
                    SettingsSection(
                        title = t("settings.users.roles.title") + " · ${granting.size}",
                        footer = t("settings.users.permissions.rolesHint"),
                        rows = roles.map { role ->
                            checklistRow(
                                role.name, role.description, role.id == "admin" || role.id in granting,
                                locked = !AdminAccess.canEdit(role, granted) || saving,
                                badge = t("settings.users.roles.system").takeIf { role.isDefault },
                                onToggle = {
                                    saving = true
                                    scope.launch {
                                        try {
                                            val current = container.adminService.role(role.id).permissions.map { it.id }
                                            container.adminService.setRolePermissions(role.id, AdminForms.toggled(current, id, role.id !in granting))
                                            permission = container.adminService.permission(id)
                                        } catch (e: CancellationException) {
                                            throw e
                                        } catch (_: Exception) {
                                            snackbar.showSnackbar(t("settings.users.roles.saveFailed"))
                                        }
                                        saving = false
                                    }
                                },
                            )
                        },
                    )
                }
            }
        }
    }
}
