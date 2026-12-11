package app.parchment.components.admin

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import app.parchment.LocalAppContainer
import app.parchment.components.settings.EditorDialog
import app.parchment.components.settings.SettingsSection
import app.parchment.lib.admin.AdminForms
import app.parchment.lib.api.ApiException
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.types.AdminPermission
import app.parchment.types.AdminUserDetail
import app.parchment.types.AdminUserUpdate
import app.parchment.types.NewRole
import app.parchment.types.Role
import app.parchment.types.RoleRecord
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Runs [block], returning null on success or the server's message, else [fallback]. */
private suspend fun attempt(fallback: String, block: suspend () -> Unit): String? = try {
    block()
    null
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    (e as? ApiException)?.serverMessage ?: fallback
}

@Composable
private fun ErrorText(message: String?) {
    message?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
}

/** Invite user, as `InviteUserForm.vue`: an email and the roles the inviter may grant, `user` preselected. */
@Composable
fun InviteUserDialog(roles: List<Role>, onDismiss: () -> Unit, onInvited: (String) -> Unit) {
    val container = LocalAppContainer.current
    val t = rememberTranslate()
    val scope = rememberCoroutineScope()
    var email by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf(setOf("user")) }
    var sending by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val address = email.trim()
    EditorDialog(
        title = t("settings.users.users.invite"),
        onDismiss = onDismiss,
        action = t("settings.users.users.inviteAction") to {
            sending = true
            scope.launch {
                error = attempt(t("settings.users.users.inviteFailed")) {
                    container.adminService.invite(address, roles.map { it.id }.filter { it in selected })
                }
                sending = false
                if (error == null) {
                    onInvited(address)
                    onDismiss()
                }
            }
        },
        actionEnabled = AdminForms.isEmail(address),
        busy = sending,
    ) {
        OutlinedTextField(
            value = email,
            onValueChange = { email = it },
            label = { Text(t("settings.users.users.email")) },
            singleLine = true,
            isError = address.isNotEmpty() && !AdminForms.isEmail(address),
            supportingText = if (address.isNotEmpty() && !AdminForms.isEmail(address)) ({ Text(t("settings.users.users.emailInvalid")) }) else null,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, autoCorrectEnabled = false),
            modifier = Modifier.fillMaxWidth(),
        )
        ErrorText(error)
        if (roles.any { it.id != "user" }) {
            SettingsSection(
                title = t("settings.users.roles.title"),
                rows = roles.map { role ->
                    checklistRow(role.name, role.description, role.id in selected, locked = false, onToggle = {
                        selected = if (role.id in selected) selected - role.id else selected + role.id
                    })
                },
            )
        }
    }
}

/** Edit a user, as `UserEditForm.vue`: names and email, all required, and their roles. */
@Composable
fun UserEditorDialog(user: AdminUserDetail, roles: List<Role>, onDismiss: () -> Unit, onSaved: () -> Unit) {
    val container = LocalAppContainer.current
    val t = rememberTranslate()
    val scope = rememberCoroutineScope()
    var firstName by remember { mutableStateOf(user.firstName.orEmpty()) }
    var lastName by remember { mutableStateOf(user.lastName.orEmpty()) }
    var email by remember { mutableStateOf(user.email) }
    var selected by remember { mutableStateOf(user.roles.map { it.id }.toSet()) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    EditorDialog(
        title = t("settings.users.users.editTitle", mapOf("name" to user.fullName.ifEmpty { user.email })),
        onDismiss = onDismiss,
        action = t("general.save") to {
            saving = true
            scope.launch {
                error = attempt(t("settings.users.users.updateFailed")) {
                    container.adminService.updateUser(
                        user.id, AdminUserUpdate(firstName.trim(), lastName.trim(), email.trim(), roles.map { it.id }.filter { it in selected }),
                    )
                }
                saving = false
                if (error == null) {
                    onSaved()
                    onDismiss()
                }
            }
        },
        actionEnabled = AdminForms.canSaveUser(firstName, lastName, email),
        busy = saving,
    ) {
        val names = KeyboardOptions(capitalization = KeyboardCapitalization.Words)
        OutlinedTextField(firstName, { firstName = it }, Modifier.fillMaxWidth(), label = { Text(t("onboarding.profile.firstName")) }, singleLine = true,
            isError = firstName.isBlank(), supportingText = if (firstName.isBlank()) ({ Text(t("settings.integrations.validation.required")) }) else null, keyboardOptions = names)
        OutlinedTextField(lastName, { lastName = it }, Modifier.fillMaxWidth(), label = { Text(t("onboarding.profile.lastName")) }, singleLine = true,
            isError = lastName.isBlank(), supportingText = if (lastName.isBlank()) ({ Text(t("settings.integrations.validation.required")) }) else null, keyboardOptions = names)
        OutlinedTextField(email, { email = it }, Modifier.fillMaxWidth(), label = { Text(t("settings.users.users.email")) }, singleLine = true,
            isError = !AdminForms.isEmail(email.trim()),
            supportingText = if (!AdminForms.isEmail(email.trim())) ({ Text(t("settings.users.users.emailInvalid")) }) else null,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, autoCorrectEnabled = false))
        ErrorText(error)
        SettingsSection(
            title = t("settings.users.roles.title"),
            rows = roles.map { role ->
                checklistRow(role.name, role.description, role.id in selected, locked = false, onToggle = {
                    selected = if (role.id in selected) selected - role.id else selected + role.id
                })
            },
        )
    }
}

/** Create a role (`RoleForm.vue`), or edit a custom [role]'s name and description. */
@Composable
fun RoleEditorDialog(role: RoleRecord?, existingIds: List<String>, onDismiss: () -> Unit, onSaved: (String) -> Unit) {
    val container = LocalAppContainer.current
    val t = rememberTranslate()
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(role?.name.orEmpty()) }
    var description by remember { mutableStateOf(role?.description.orEmpty()) }
    var selected by remember { mutableStateOf(emptySet<String>()) }
    var permissions by remember { mutableStateOf<List<AdminPermission>>(emptyList()) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val generatedId = AdminForms.roleId(name)
    LaunchedEffect(Unit) {
        if (role == null) permissions = runCatching { container.adminService.permissions() }.getOrDefault(emptyList())
    }
    EditorDialog(
        title = t(if (role == null) "settings.users.roles.create" else "settings.users.roles.editTitle"),
        onDismiss = onDismiss,
        action = t(if (role == null) "general.create" else "general.save") to {
            saving = true
            scope.launch {
                error = attempt(t("settings.users.roles.updateFailed")) {
                    if (role != null) container.adminService.updateRole(role.id, name.trim(), description.trim())
                    else container.adminService.createRole(NewRole(generatedId, name.trim(), description.trim(), permissions.map { it.id }.filter { it in selected }))
                }
                saving = false
                if (error == null) {
                    onSaved(t(if (role == null) "settings.users.roles.created" else "settings.users.roles.updated"))
                    onDismiss()
                }
            }
        },
        actionEnabled = if (role == null) AdminForms.canCreateRole(name, existingIds) else name.isNotBlank(),
        busy = saving,
    ) {
        val duplicate = role == null && AdminForms.isDuplicateRole(name, existingIds)
        OutlinedTextField(
            name, { name = it }, Modifier.fillMaxWidth(), label = { Text(t("general.name")) }, singleLine = true, isError = duplicate,
            supportingText = if (role == null && generatedId.isNotEmpty()) {
                { Text(if (duplicate) t("settings.users.roles.duplicate") else t("settings.users.roles.idPreview", mapOf("id" to generatedId))) }
            } else null,
        )
        OutlinedTextField(description, { description = it }, Modifier.fillMaxWidth(), label = { Text(t("general.description")) }, minLines = 2)
        ErrorText(error)
        if (role == null) {
            SettingsSection(
                title = t("settings.users.permissions.title"),
                rows = permissions.map { permission ->
                    checklistRow(permission.name, permission.id, permission.id in selected, locked = false, onToggle = {
                        selected = if (permission.id in selected) selected - permission.id else selected + permission.id
                    })
                },
            )
        }
    }
}
