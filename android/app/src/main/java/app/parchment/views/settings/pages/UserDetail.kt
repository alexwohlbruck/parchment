package app.parchment.views.settings.pages

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.admin.MonoText
import app.parchment.components.admin.TypeToConfirmDialog
import app.parchment.components.admin.UserEditorDialog
import app.parchment.components.settings.Refresh
import app.parchment.components.settings.SettingsChevron
import app.parchment.components.settings.SettingsIcon
import app.parchment.components.settings.SettingsPage
import app.parchment.components.settings.SettingsRow
import app.parchment.components.settings.SettingsSection
import app.parchment.components.settings.SettingsSectionTitle
import app.parchment.components.ui.Avatar
import app.parchment.lib.api.ApiException
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.settings.AdminAccess
import app.parchment.lib.time.mediumDate
import app.parchment.router.LocalLaunchOptions
import app.parchment.router.Route
import app.parchment.types.AdminUserDetail
import app.parchment.types.PermissionId
import app.parchment.types.Role
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** One user, as `UserDetail.vue`: who they are, their roles and effective permissions, with edit and delete. */
@Composable
fun UserDetail(id: String, onNavigate: (Route) -> Unit, onBack: () -> Unit) {
    val container = LocalAppContainer.current
    val t = rememberTranslate()
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val granted by container.authStore.permissions.collectAsStateWithLifecycle()
    val me by container.authStore.me.collectAsStateWithLifecycle()
    val sheet = LocalLaunchOptions.current.settingsSheet
    var user by remember { mutableStateOf<AdminUserDetail?>(null) }
    var roles by remember { mutableStateOf<List<Role>>(emptyList()) }
    var notFound by remember { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }

    suspend fun load() {
        try {
            user = container.adminService.user(id)
            roles = runCatching { container.adminService.roles() }.getOrDefault(emptyList())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            notFound = (e as? ApiException)?.status == 404
            if (!notFound) snackbar.showSnackbar(t("auth.server.status.unreachable"))
        }
    }

    LaunchedEffect(id) {
        load()
        if (sheet == "edit") editing = true
    }

    val loaded = user
    SettingsPage(
        loaded?.let { it.fullName.ifEmpty { it.email } } ?: t("settings.user-detail.title"), onBack,
        refresh = Refresh(refreshing) { scope.launch { refreshing = true; load(); refreshing = false } },
        snackbarHostState = snackbar,
        actions = {
            if (loaded != null && PermissionId.USERS_UPDATE.id in granted) TextButton(onClick = { editing = true }) { Text(t("general.edit")) }
        },
    ) {
        when {
            notFound -> item { Text(t("settings.users.users.notFound"), Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            loaded == null -> item { SettingsSection(listOf(SettingsRow(headline = "", loading = true))) }
            else -> {
                item {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Avatar(loaded.picture, initials(loaded.firstName, loaded.lastName, loaded.email), size = 64.dp)
                        Column {
                            Text(loaded.fullName.ifEmpty { loaded.email }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                            if (loaded.fullName.isNotEmpty()) Text(loaded.email, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            loaded.alias?.let { Text("@$it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                    }
                }
                item {
                    SettingsSection(
                        listOf(
                            SettingsRow(t("settings.users.detail.id"), trailing = { MonoText(loaded.id) }),
                            SettingsRow(t("settings.users.detail.created"), trailing = { Text(loaded.createdAt?.let(::mediumDate) ?: "—") }),
                            SettingsRow(t("settings.users.detail.sessions"), trailing = { Text(loaded.sessionCount.toString()) }),
                        ),
                    )
                }
                item {
                    SettingsSection(
                        title = t("settings.users.roles.title"),
                        rows = loaded.roles.map { role ->
                            SettingsRow(role.name, trailing = { SettingsChevron() },
                                onClick = if (PermissionId.ROLES_READ.id in granted) ({ onNavigate(Route.RoleDetail(role.id)) }) else null)
                        }.ifEmpty { listOf(SettingsRow(t("settings.users.detail.noRoles"))) },
                    )
                }
                item {
                    val filtered = loaded.permissions.filter { query.isBlank() || query.trim().lowercase().let { q -> q in it.id.lowercase() || q in it.name.lowercase() } }
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SettingsSectionTitle(
                            t("settings.users.detail.permissions") + " · " +
                                t.plural("settings.users.detail.permissionCount", loaded.permissions.size, mapOf("count" to loaded.permissions.size.toString())),
                        )
                        if (loaded.permissions.isNotEmpty()) {
                            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), placeholder = { Text(t("settings.users.detail.filterPermissions")) }, singleLine = true,
                                leadingIcon = { SettingsIcon(painterResource(R.drawable.ic_search)) })
                        }
                        SettingsSection(
                            filtered.map { SettingsRow(it.name, caption = { MonoText(it.id) }) }
                                .ifEmpty { listOf(SettingsRow(t("settings.users.detail.noPermissions"))) },
                        )
                    }
                }
                if (AdminAccess.canDeleteUser(loaded.id, me?.id, granted)) item {
                    SettingsSection(listOf(SettingsRow(t("general.delete"), leading = { SettingsIcon(painterResource(R.drawable.ic_delete)) }, destructive = true, onClick = { deleting = true })))
                }
            }
        }
    }

    if (editing && loaded != null) {
        UserEditorDialog(loaded, roles, onDismiss = { editing = false }) {
            scope.launch {
                load()
                snackbar.showSnackbar(t("settings.users.users.updated"))
            }
        }
    }

    if (deleting && loaded != null) {
        TypeToConfirmDialog(
            title = t("settings.users.users.deleteTitle", mapOf("name" to loaded.fullName.ifEmpty { t("settings.users.users.thisUser") })),
            message = t("settings.users.users.deleteDescription"),
            value = "delete-user",
            onConfirm = {
                scope.launch {
                    if (runCatching { container.adminService.deleteUser(id) }.isSuccess) onBack()
                    else snackbar.showSnackbar(t("settings.users.users.deleteFailed"))
                }
            },
            onDismiss = { deleting = false },
        )
    }
}
