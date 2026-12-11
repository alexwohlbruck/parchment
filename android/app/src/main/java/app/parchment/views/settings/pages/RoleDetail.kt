package app.parchment.views.settings.pages

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.admin.MonoText
import app.parchment.components.admin.RoleEditorDialog
import app.parchment.components.admin.TypeToConfirmDialog
import app.parchment.components.admin.checklistRow
import app.parchment.components.settings.Refresh
import app.parchment.components.settings.SettingsChevron
import app.parchment.components.settings.SettingsIcon
import app.parchment.components.settings.SettingsPage
import app.parchment.components.settings.SettingsRow
import app.parchment.components.settings.SettingsSection
import app.parchment.components.ui.Avatar
import app.parchment.lib.admin.AdminForms
import app.parchment.lib.api.ApiException
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.settings.AdminAccess
import app.parchment.router.Route
import app.parchment.types.AdminPermission
import app.parchment.types.PermissionId
import app.parchment.types.RoleRecord
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** One role, as `RoleDetail.vue`: its permissions as a checklist and the users who hold it. */
@Composable
fun RoleDetail(id: String, onNavigate: (Route) -> Unit, onBack: () -> Unit) {
    val container = LocalAppContainer.current
    val t = rememberTranslate()
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val granted by container.authStore.permissions.collectAsStateWithLifecycle()
    var role by remember { mutableStateOf<RoleRecord?>(null) }
    var permissions by remember { mutableStateOf<List<AdminPermission>>(emptyList()) }
    var notFound by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }

    suspend fun load() {
        try {
            role = container.adminService.role(id)
            permissions = container.adminService.permissions()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            notFound = (e as? ApiException)?.status == 404
            if (!notFound) snackbar.showSnackbar(t("auth.server.status.unreachable"))
        }
    }

    LaunchedEffect(id) { load() }

    val loaded = role
    val canEdit = loaded != null && AdminAccess.canEdit(loaded.role, granted)
    SettingsPage(
        loaded?.name ?: t("settings.role-detail.title"), onBack,
        refresh = Refresh(refreshing) { scope.launch { refreshing = true; load(); refreshing = false } },
        snackbarHostState = snackbar,
        actions = { if (canEdit) TextButton(onClick = { editing = true }) { Text(t("general.edit")) } },
    ) {
        when {
            notFound -> item { Text(t("settings.users.roles.notFound"), Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            loaded == null -> item { SettingsSection(listOf(SettingsRow(headline = "", loading = true))) }
            else -> {
                item {
                    SettingsSection(
                        listOfNotNull(
                            loaded.description.ifBlank { null }?.let { SettingsRow(it) },
                            SettingsRow(t("settings.users.detail.id"), trailing = { MonoText(loaded.id) }),
                            SettingsRow(t("general.type"), trailing = { Text(t(if (loaded.isDefault) "settings.users.roles.system" else "settings.users.roles.custom")) }),
                        ),
                    )
                }
                item {
                    val held = loaded.permissions.map { it.id }.toSet()
                    SettingsSection(
                        title = t("settings.users.permissions.title"),
                        footer = when {
                            loaded.id == "admin" -> t("settings.users.roles.adminAll")
                            loaded.isDefault -> t("settings.users.roles.systemLocked")
                            else -> null
                        },
                        rows = permissions.map { permission ->
                            checklistRow(permission.name, permission.id, loaded.id == "admin" || permission.id in held, locked = !canEdit || saving, onToggle = {
                                saving = true
                                scope.launch {
                                    try {
                                        container.adminService.setRolePermissions(id, AdminForms.toggled(held.toList(), permission.id, permission.id !in held))
                                        role = container.adminService.role(id)
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (_: Exception) {
                                        snackbar.showSnackbar(t("settings.users.roles.saveFailed"))
                                    }
                                    saving = false
                                }
                            })
                        },
                    )
                }
                if (loaded.users.isNotEmpty()) item {
                    SettingsSection(
                        title = t("settings.users.roles.assignedUsers") + " · ${loaded.users.size}",
                        rows = loaded.users.map { user ->
                            SettingsRow(
                                headline = user.fullName.ifEmpty { user.email },
                                supporting = user.email.takeIf { user.fullName.isNotEmpty() },
                                leading = { Avatar(user.picture, initials(user.firstName, user.lastName, user.email), size = 32.dp) },
                                trailing = { SettingsChevron() },
                                onClick = if (PermissionId.USERS_READ.id in granted) ({ onNavigate(Route.UserDetail(user.id)) }) else null,
                            )
                        },
                    )
                }
                if (AdminAccess.canDelete(loaded.role, granted)) item {
                    SettingsSection(listOf(SettingsRow(t("general.delete"), leading = { SettingsIcon(painterResource(R.drawable.ic_delete)) }, destructive = true, onClick = { deleting = true })))
                }
            }
        }
    }

    if (editing && loaded != null) {
        RoleEditorDialog(loaded, emptyList(), onDismiss = { editing = false }) { message ->
            scope.launch {
                load()
                snackbar.showSnackbar(message)
            }
        }
    }

    if (deleting && loaded != null) {
        TypeToConfirmDialog(
            title = t("settings.users.roles.deleteTitle", mapOf("name" to loaded.name)),
            message = t.plural("settings.users.roles.deleteDescription", loaded.users.size, mapOf("count" to loaded.users.size.toString())),
            value = loaded.id,
            onConfirm = {
                scope.launch {
                    if (runCatching { container.adminService.deleteRole(id) }.isSuccess) onBack()
                    else snackbar.showSnackbar(t("settings.users.roles.deleteFailed"))
                }
            },
            onDismiss = { deleting = false },
        )
    }
}
