package app.parchment.views.settings.pages

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import android.graphics.Bitmap
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.auth.DeleteAccountDialog
import app.parchment.components.auth.SignOutDialog
import app.parchment.components.moderation.BlockedDialog
import app.parchment.components.dataexport.DataExportDialog
import app.parchment.components.library.libraryimport.LibraryImportDialog
import app.parchment.components.identity.IdentitySettings
import app.parchment.components.identity.RecoveryWordsDialog
import app.parchment.components.identity.RecoveryWordsMode
import app.parchment.components.profile.AvatarPicker
import app.parchment.components.profile.NameEditorDialog
import app.parchment.components.profile.encodeAvatar
import app.parchment.components.settings.SettingsChevron
import app.parchment.components.settings.SettingsIcon
import app.parchment.components.settings.SettingsPage
import app.parchment.components.settings.SettingsRow
import app.parchment.components.settings.SettingsSection
import app.parchment.components.ui.TextPlaceholder
import app.parchment.lib.profile.SourceRect
import app.parchment.lib.profile.trimmedOrNull
import app.parchment.router.LocalLaunchOptions
import app.parchment.router.Route
import app.parchment.router.SettingsPreview
import app.parchment.types.User
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun AccountPage(route: Route.Account, onNavigate: (Route) -> Unit, onBack: () -> Unit) {
    val container = LocalAppContainer.current
    val me by container.authStore.me.collectAsStateWithLifecycle()
    val launch = LocalLaunchOptions.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var editingName by remember { mutableStateOf(launch.settingsPreview == SettingsPreview.EditName) }
    var photoBusy by remember { mutableStateOf(false) }
    var confirmSignOut by remember { mutableStateOf(false) }
    var confirmDeletion by remember { mutableStateOf(false) }
    var showingBlocked by remember { mutableStateOf(route.section == "blocked") }

    var recoveryWords by remember { mutableStateOf<RecoveryWordsMode?>(null) }
    val preview = launch.settingsPreview?.routeName
    var importing by remember { mutableStateOf(route.section == "import" || preview?.startsWith("import-") == true) }
    var exporting by remember { mutableStateOf(route.section == "export" || preview?.startsWith("export-") == true) }

    fun photoChange(block: suspend () -> Unit) {
        photoBusy = true
        scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                snackbar.showSnackbar(resources.getString(R.string.profilePhoto__saveFailed))
            }
            photoBusy = false
        }
    }

    val upload = { image: Bitmap, rect: SourceRect ->
        photoChange {
            val picture = container.userService.uploadAvatar(encodeAvatar(image, rect))
            container.authStore.updateMe { it.copy(picture = picture) }
        }
    }
    val remove = {
        photoChange {
            container.userService.deleteAvatar()
            container.authStore.updateMe { it.copy(picture = null) }
        }
    }

    SettingsPage(
        stringResource(R.string.settings__account__title), onBack,
        snackbarHostState = snackbar,
        scrollToItem = if (route.section == "user") 0 else null,
    ) {
        item {
            ProfileHeader(
                me,
                photoBusy,
                photoMenuOpen = launch.settingsPreview == SettingsPreview.PhotoMenu,
                onEdit = { editingName = true },
                onUpload = upload,
                onRemove = remove,
                onUnreadable = { scope.launch { snackbar.showSnackbar(resources.getString(R.string.profilePhoto__unreadable)) } },
            )
        }
        item {
            SettingsSection(
                listOf(
                    SettingsRow(
                        headline = stringResource(R.string.settings__account__sessions__title),
                        leading = { SettingsIcon(painterResource(R.drawable.ic_devices)) },
                        trailing = { SettingsChevron() },
                        onClick = { onNavigate(Route.Sessions) },
                    ),
                    SettingsRow(
                        headline = stringResource(R.string.settings__account__passkeys__title),
                        leading = { SettingsIcon(painterResource(R.drawable.ic_passkey)) },
                        trailing = { SettingsChevron() },
                        onClick = { onNavigate(Route.Passkeys) },
                    ),
                ),
            )
        }
        item {
            SettingsSection(
                listOf(
                    SettingsRow(
                        headline = stringResource(R.string.libraryImport__title),
                        supporting = stringResource(R.string.libraryImport__description),
                        leading = { SettingsIcon(painterResource(R.drawable.ic_upload)) },
                        onClick = { importing = true },
                    ),
                    SettingsRow(
                        headline = stringResource(R.string.dataExport__title),
                        supporting = stringResource(R.string.dataExport__description),
                        leading = { SettingsIcon(painterResource(R.drawable.ic_download)) },
                        onClick = { exporting = true },
                    ),
                ),
            )
        }
        item {
            SettingsSection(
                listOf(
                    SettingsRow(
                        headline = stringResource(R.string.settings__account__blocked__title),
                        leading = { SettingsIcon(painterResource(R.drawable.ic_block)) },
                        onClick = { showingBlocked = true },
                    ),
                ),
            )
        }
        item {
            SettingsSection(
                listOf(
                    SettingsRow(
                        headline = stringResource(R.string.palette__commands__signOut__name),
                        leading = { SettingsIcon(painterResource(R.drawable.ic_logout)) },
                        onClick = { confirmSignOut = true },
                        destructive = true,
                    ),
                    SettingsRow(
                        headline = stringResource(R.string.settings__account__deleteAccount__title),
                        leading = { SettingsIcon(painterResource(R.drawable.ic_delete)) },
                        onClick = { confirmDeletion = true },
                        destructive = true,
                    ),
                ),
            )
        }
        item { IdentitySettings { recoveryWords = it } }
    }

    if (editingName) me?.let { user ->
        NameEditorDialog(
            user.firstName, user.lastName,
            onSave = { first, last ->
                val firstName = trimmedOrNull(first)
                val lastName = trimmedOrNull(last)
                container.userService.updateMyProfile(firstName, lastName)
                container.authStore.updateMe { it.copy(firstName = firstName, lastName = lastName) }
            },
            onDismiss = { editingName = false },
        )
    }
    if (confirmSignOut) SignOutDialog { confirmSignOut = false }
    if (confirmDeletion) DeleteAccountDialog { confirmDeletion = false }
    if (showingBlocked) BlockedDialog { showingBlocked = false }
    recoveryWords?.let { mode -> RecoveryWordsDialog(mode) { recoveryWords = null } }
    if (importing) LibraryImportDialog(onDismiss = { importing = false }, preview = preview?.takeIf { it.startsWith("import-") })
    if (exporting) DataExportDialog(onDismiss = { exporting = false }, privatePreview = preview == "export-private")
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ProfileHeader(
    me: User?,
    photoBusy: Boolean,
    photoMenuOpen: Boolean,
    onEdit: () -> Unit,
    onUpload: (Bitmap, SourceRect) -> Unit,
    onRemove: () -> Unit,
    onUnreadable: () -> Unit,
) {
    Surface(
        shape = ListItemDefaults.segmentedShapes(0, 1).shape,
        color = ListItemDefaults.segmentedColors().containerColor,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            AvatarPicker(
                me?.picture, me?.initials, photoBusy,
                onUpload = onUpload, onRemove = onRemove, onUnreadable = onUnreadable,
                initiallyOpen = photoMenuOpen,
            )
            Column(Modifier.weight(1f)) {
                if (me == null) {
                    TextPlaceholder(120.dp)
                } else {
                    Text(
                        displayName(me) ?: stringResource(R.string.settings__account__user__setName),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = if (displayName(me) == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        me.email,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            FilledTonalButton(onClick = onEdit, enabled = me != null, contentPadding = ButtonDefaults.SmallContentPadding) {
                Icon(painterResource(R.drawable.ic_edit), contentDescription = null, modifier = Modifier.size(ButtonDefaults.SmallIconSize))
                Text(stringResource(R.string.general__edit), modifier = Modifier.padding(start = ButtonDefaults.IconSpacing))
            }
        }
    }
}

private fun displayName(user: User) = listOfNotNull(user.firstName, user.lastName).joinToString(" ").trim().ifEmpty { null }
