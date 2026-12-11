package app.parchment.views.settings.pages

import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.admin.InviteUserDialog
import app.parchment.components.admin.TypeToConfirmDialog
import app.parchment.components.settings.Refresh
import app.parchment.components.settings.SettingsChevron
import app.parchment.components.settings.SettingsIcon
import app.parchment.components.settings.SettingsPage
import app.parchment.components.settings.SettingsRow
import app.parchment.components.settings.SettingsSection
import app.parchment.components.ui.Avatar
import app.parchment.lib.i18n.Translate
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.settings.AdminAccess
import app.parchment.router.LocalLaunchOptions
import app.parchment.router.Route
import app.parchment.types.AdminUser
import app.parchment.types.PermissionId
import app.parchment.types.Role
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private const val PAGE_SIZE = 25

/** Settings → Users & Roles (`UsersPage.vue`, `UserTable.vue`): Roles and Permissions, then every user, a page at a time. */
@Composable
fun UsersPage(onNavigate: (Route) -> Unit, onBack: () -> Unit) {
    val container = LocalAppContainer.current
    val t = rememberTranslate()
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val granted by container.authStore.permissions.collectAsStateWithLifecycle()
    val me by container.authStore.me.collectAsStateWithLifecycle()
    val sheet = LocalLaunchOptions.current.settingsSheet
    var users by remember { mutableStateOf<List<AdminUser>?>(null) }
    var total by remember { mutableStateOf(0) }
    var page by remember { mutableStateOf(0) }
    var loadingMore by remember { mutableStateOf(false) }
    var roles by remember { mutableStateOf<List<Role>>(emptyList()) }
    var refreshing by remember { mutableStateOf(false) }
    var inviting by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<AdminUser?>(null) }
    val canReadUsers = PermissionId.USERS_READ.id in granted

    suspend fun reload() {
        if (!canReadUsers) return
        try {
            val first = container.adminService.users(1, PAGE_SIZE)
            users = first.data
            total = first.total
            page = 1
            roles = runCatching { container.adminService.roles() }.getOrDefault(emptyList())
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            scope.launch {
                if (snackbar.showSnackbar(t("auth.server.status.unreachable"), t("general.retry")) == SnackbarResult.ActionPerformed) reload()
            }
        }
    }

    fun loadMore() {
        val loaded = users ?: return
        if (loadingMore || loaded.size >= total) return
        loadingMore = true
        scope.launch {
            runCatching { container.adminService.users(page + 1, PAGE_SIZE) }.getOrNull()?.let { next ->
                page = next.page
                total = next.total
                users = loaded + next.data.filter { user -> loaded.none { it.id == user.id } }
            }
            loadingMore = false
        }
    }

    LaunchedEffect(canReadUsers) {
        reload()
        if (sheet == "invite") inviting = true
    }

    SettingsPage(
        t("settings.users.title"), onBack,
        refresh = Refresh(refreshing) { scope.launch { refreshing = true; reload(); refreshing = false } },
        snackbarHostState = snackbar,
        actions = {
            if (PermissionId.USERS_CREATE.id in granted) {
                IconButton(onClick = { inviting = true }) { Icon(painterResource(R.drawable.ic_person_add), contentDescription = t("settings.users.users.invite")) }
            }
        },
    ) {
        val links = listOfNotNull(
            SettingsRow(t("settings.users.roles.title"), leading = { SettingsIcon(painterResource(R.drawable.ic_verified_user)) }, trailing = { SettingsChevron() },
                onClick = { onNavigate(Route.Roles) }).takeIf { PermissionId.ROLES_READ.id in granted },
            SettingsRow(t("settings.users.permissions.title"), leading = { SettingsIcon(painterResource(R.drawable.ic_shield)) }, trailing = { SettingsChevron() },
                onClick = { onNavigate(Route.Permissions) }).takeIf { PermissionId.PERMISSIONS_READ.id in granted },
        )
        if (links.isNotEmpty()) item { SettingsSection(links) }
        if (canReadUsers) item {
            SettingsSection(
                title = t("settings.users.users.title"),
                rows = when {
                    users == null -> listOf(SettingsRow(headline = "", loading = true))
                    users.orEmpty().isEmpty() -> listOf(SettingsRow(headline = t("settings.users.users.empty")))
                    else -> users.orEmpty().map { user ->
                        userRow(user, t, onClick = { onNavigate(Route.UserDetail(user.id)) }) {
                            if (AdminAccess.canDeleteUser(user.id, me?.id, granted)) {
                                IconButton(onClick = { deleting = user }) {
                                    Icon(painterResource(R.drawable.ic_delete), contentDescription = t("general.delete"), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    } + listOfNotNull(
                        when {
                            loadingMore -> SettingsRow(headline = "", loading = true)
                            users.orEmpty().size < total -> SettingsRow(headline = t("general.more"), leading = { SettingsIcon(painterResource(R.drawable.ic_expand_more)) }, onClick = ::loadMore)
                            else -> null
                        },
                    )
                },
            )
        }
    }

    if (inviting) {
        val held = users.orEmpty().find { it.id == me?.id }?.roles.orEmpty().map { it.id }.toSet()
        InviteUserDialog(AdminAccess.grantableRoles(roles, granted, held), onDismiss = { inviting = false }) { email ->
            scope.launch {
                reload()
                snackbar.showSnackbar(t("messages.invitationSent", mapOf("email" to email)))
            }
        }
    }

    deleting?.let { user ->
        TypeToConfirmDialog(
            title = t("settings.users.users.deleteTitle", mapOf("name" to user.fullName.ifEmpty { t("settings.users.users.thisUser") })),
            message = t("settings.users.users.deleteDescription"),
            value = "delete-user",
            onConfirm = {
                scope.launch {
                    val result = runCatching { container.adminService.deleteUser(user.id) }
                    if (result.isSuccess) {
                        users = users?.filter { it.id != user.id }
                        total -= 1
                    }
                    snackbar.showSnackbar(t(if (result.isSuccess) "settings.users.users.deleted" else "settings.users.users.deleteFailed"))
                }
            },
            onDismiss = { deleting = null },
        )
    }
}

/** A user's row: avatar, name or email, then email, roles and sessions; Invited for those who haven't finished onboarding. */
fun userRow(user: AdminUser, t: Translate, onClick: () -> Unit, trailing: (@androidx.compose.runtime.Composable () -> Unit)? = null) = SettingsRow(
    headline = user.fullName.ifEmpty { user.email },
    supporting = listOfNotNull(
        t("settings.users.users.status.invited").takeIf { user.onboardingCompletedAt == null },
        user.email.takeIf { user.fullName.isNotEmpty() },
        user.roles.joinToString(", ") { it.name }.ifEmpty { null },
        t.plural("settings.users.users.sessions", user.sessionCount, mapOf("count" to user.sessionCount.toString())),
    ).joinToString(" · "),
    leading = { Avatar(user.picture, initials(user.firstName, user.lastName, user.email), size = 32.dp) },
    trailing = trailing,
    onClick = onClick,
)

internal fun initials(first: String?, last: String?, email: String) =
    listOfNotNull(first, last).mapNotNull { it.firstOrNull() }.joinToString("").uppercase().ifEmpty { email.take(1).uppercase() }

