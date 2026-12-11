package app.parchment.views.settings.pages

import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.painterResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.admin.MonoText
import app.parchment.components.admin.RoleEditorDialog
import app.parchment.components.admin.TypeToConfirmDialog
import app.parchment.components.settings.Refresh
import app.parchment.components.settings.SettingsPage
import app.parchment.components.settings.SettingsRow
import app.parchment.components.settings.SettingsSection
import app.parchment.lib.i18n.Translate
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.settings.AdminAccess
import app.parchment.router.LocalLaunchOptions
import app.parchment.router.Route
import app.parchment.types.PermissionId
import app.parchment.types.Role
import kotlinx.coroutines.launch

/** Roles, as `RoleTable.vue`: every role, with create and, for custom roles, delete. */
@Composable
fun RolesPage(onNavigate: (Route) -> Unit, onBack: () -> Unit) {
    val container = LocalAppContainer.current
    val t = rememberTranslate()
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val granted by container.authStore.permissions.collectAsStateWithLifecycle()
    val sheet = LocalLaunchOptions.current.settingsSheet
    var roles by remember { mutableStateOf<List<Role>?>(null) }
    var refreshing by remember { mutableStateOf(false) }
    var creating by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Role?>(null) }

    suspend fun load() {
        roles = runCatching { container.adminService.roles() }.getOrNull() ?: roles
        if (roles == null) snackbar.showSnackbar(t("auth.server.status.unreachable"))
    }

    LaunchedEffect(Unit) {
        load()
        if (sheet == "create") creating = true
    }

    SettingsPage(
        t("settings.users.roles.title"), onBack,
        refresh = Refresh(refreshing) { scope.launch { refreshing = true; load(); refreshing = false } },
        snackbarHostState = snackbar,
        actions = {
            if (PermissionId.ROLES_CREATE.id in granted) {
                IconButton(onClick = { creating = true }) { Icon(painterResource(R.drawable.ic_add), contentDescription = t("settings.users.roles.create")) }
            }
        },
    ) {
        item {
            SettingsSection(
                roles?.map { role ->
                    roleRow(role, t, onClick = { onNavigate(Route.RoleDetail(role.id)) }) {
                        if (AdminAccess.canDelete(role, granted)) IconButton(onClick = { deleting = role }) {
                            Icon(painterResource(R.drawable.ic_delete), contentDescription = t("general.delete"))
                        }
                    }
                } ?: listOf(SettingsRow(headline = "", loading = true)),
            )
        }
    }

    if (creating) {
        RoleEditorDialog(null, roles.orEmpty().map { it.id }, onDismiss = { creating = false }) { message ->
            scope.launch {
                load()
                snackbar.showSnackbar(message)
            }
        }
    }

    deleting?.let { role ->
        TypeToConfirmDialog(
            title = t("settings.users.roles.deleteTitle", mapOf("name" to role.name)),
            message = t.plural("settings.users.roles.deleteDescription", 0),
            value = role.id,
            onConfirm = {
                scope.launch {
                    val deleted = runCatching { container.adminService.deleteRole(role.id) }.isSuccess
                    if (deleted) roles = roles?.filter { it.id != role.id }
                    snackbar.showSnackbar(t(if (deleted) "settings.users.roles.deleted" else "settings.users.roles.deleteFailed"))
                }
            },
            onDismiss = { deleting = null },
        )
    }
}

/** A role's row: the name, whether it's built in and the description, with the id under them. */
fun roleRow(role: Role, t: Translate, onClick: () -> Unit, trailing: (@Composable () -> Unit)? = null) = SettingsRow(
    headline = role.name,
    supporting = listOfNotNull(t(if (role.isDefault) "settings.users.roles.system" else "settings.users.roles.custom"), role.description.ifBlank { null })
        .joinToString(" · "),
    caption = { MonoText(role.id) },
    trailing = trailing,
    onClick = onClick,
)
