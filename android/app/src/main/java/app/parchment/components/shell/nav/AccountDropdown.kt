package app.parchment.components.shell.nav

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import android.app.Activity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import app.parchment.components.command.hasHardwareKeyboard
import app.parchment.components.ui.openInAppBrowser
import app.parchment.components.ui.t
import app.parchment.services.about.GitHubReleasesService
import app.parchment.services.osm.OsmAccountService
import app.parchment.stores.AboutStore
import java.text.NumberFormat
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.auth.AccountSummary
import app.parchment.components.auth.SignOutDialog
import app.parchment.components.feedback.FeedbackDialog
import app.parchment.stores.integrations.IntegrationsStore
import app.parchment.components.ui.Avatar
import app.parchment.lib.AppInfo

/**
 * The account button and its menu: who is signed in, shortcuts and docs, Settings, About, what's new, and Sign out. [anchor] replaces the avatar button,
 * as the desktop sidebar's account row does; it gets the action that opens the menu.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AccountDropdown(
    size: Dp,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    initiallyOpen: Boolean = false,
    anchor: (@Composable (open: () -> Unit) -> Unit)? = null,
) {
    val me by LocalAppContainer.current.authStore.me.collectAsStateWithLifecycle()
    val about = LocalAppContainer.current.aboutStore
    var expanded by rememberSaveable { mutableStateOf(initiallyOpen) }
    var confirmSignOut by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf(false) }
    val container = LocalAppContainer.current
    val records by container.integrationsStore.records.collectAsStateWithLifecycle()
    val latestRelease by about.latestRelease.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    LaunchedEffect(Unit) { about.loadLatestRelease() }
    LaunchedEffect(expanded) {
        if (expanded) container.osmAccount.refreshProfile(records, container.osmConnect::refresh)
    }
    val description = stringResource(R.string.profileMenu__accountAndSettings)

    Box(modifier) {
        if (anchor != null) anchor { expanded = true } else IconButton(
            onClick = { expanded = true },
            modifier = Modifier.size(size).semantics { contentDescription = description },
        ) {
            Avatar(me?.picture, me?.initials, size = size - 8.dp)
        }
        DropdownMenuPopup(expanded = expanded, onDismissRequest = { expanded = false }) {
            val user = me
            val groups = if (user != null) 6 else 5
            var index = 0
            fun go(action: () -> Unit) {
                expanded = false
                action()
            }
            if (user != null) {
                DropdownMenuGroup(shapes = MenuDefaults.groupShape(index++, groups)) {
                    AccountSummary(user, Modifier.padding(horizontal = 16.dp, vertical = 12.dp))
                    val contributions = container.osmAccount.changesetCount(records)
                    val osmName = container.osmAccount.displayName(records)
                    if (contributions != null && osmName != null) {
                        DropdownMenuItem(
                            onClick = { go { openInAppBrowser(context, OsmAccountService.profileUrl(osmName)) } },
                            text = { Text(t("profileMenu.osmContributions", mapOf("count" to NumberFormat.getIntegerInstance().format(contributions)))) },
                            shape = MenuDefaults.standaloneItemShape,
                            leadingIcon = { Icon(painterResource(R.drawable.ic_map), contentDescription = null) },
                        )
                    }
                }
                Spacer(Modifier.height(MenuDefaults.GroupSpacing))
            }
            DropdownMenuGroup(shapes = MenuDefaults.groupShape(index++, groups)) {
                if (hasHardwareKeyboard(configuration)) {
                    DropdownMenuItem(
                        onClick = { go { (context as? Activity)?.requestShowKeyboardShortcuts() } },
                        text = { Text(t("profileMenu.shortcuts")) },
                        shape = MenuDefaults.standaloneItemShape,
                        leadingIcon = { Icon(painterResource(R.drawable.ic_keyboard), contentDescription = null) },
                    )
                }
                LinkItem(t("profileMenu.docs"), R.drawable.ic_description) { go { openInAppBrowser(context, AboutStore.DOCS_URL) } }
                LinkItem(t("profileMenu.apiDocs"), R.drawable.ic_code) { go { openInAppBrowser(context, AboutStore.API_DOCS_URL) } }
            }
            Spacer(Modifier.height(MenuDefaults.GroupSpacing))
            DropdownMenuGroup(shapes = MenuDefaults.groupShape(index++, groups)) {
                DropdownMenuItem(
                    onClick = { go(onOpenSettings) },
                    text = { Text(stringResource(R.string.settings__title)) },
                    shape = MenuDefaults.standaloneItemShape,
                    leadingIcon = { Icon(painterResource(R.drawable.ic_settings), contentDescription = null) },
                )
                if (IntegrationsStore.isFeedbackActive(records)) {
                    DropdownMenuItem(
                        onClick = { go { feedback = true } },
                        text = { Text(stringResource(R.string.feedback__title)) },
                        shape = MenuDefaults.standaloneItemShape,
                        leadingIcon = { Icon(painterResource(R.drawable.ic_feedback), contentDescription = null) },
                    )
                }
            }
            Spacer(Modifier.height(MenuDefaults.GroupSpacing))
            DropdownMenuGroup(shapes = MenuDefaults.groupShape(index++, groups)) {
                DropdownMenuItem(
                    onClick = { go { about.open.value = true } },
                    text = { Text(stringResource(R.string.about__title)) },
                    shape = MenuDefaults.standaloneItemShape,
                    leadingIcon = { Icon(painterResource(R.drawable.ic_info), contentDescription = null) },
                    supportingText = { Text("v${AppInfo.VERSION}") },
                )
            }
            Spacer(Modifier.height(MenuDefaults.GroupSpacing))
            DropdownMenuGroup(shapes = MenuDefaults.groupShape(index++, groups)) {
                Text(
                    t("profileMenu.whatsNew"),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
                LinkItem(latestRelease?.title ?: t("profileMenu.fullChangelog"), R.drawable.ic_calendar) {
                    go { openInAppBrowser(context, latestRelease?.url ?: GitHubReleasesService.RELEASES_URL) }
                }
            }
            Spacer(Modifier.height(MenuDefaults.GroupSpacing))
            DropdownMenuGroup(shapes = MenuDefaults.groupShape(index++, groups)) {
                val error = MaterialTheme.colorScheme.error
                DropdownMenuItem(
                    onClick = { go { confirmSignOut = true } },
                    text = { Text(stringResource(R.string.palette__commands__signOut__name)) },
                    shape = MenuDefaults.standaloneItemShape,
                    leadingIcon = { Icon(painterResource(R.drawable.ic_logout), contentDescription = null) },
                    colors = MenuDefaults.itemColors(textColor = error, leadingIconColor = error),
                )
            }
        }
    }

    if (confirmSignOut) SignOutDialog { confirmSignOut = false }
    if (feedback) FeedbackDialog(onDismiss = { feedback = false })
}

/** A page that opens in the in-app browser. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LinkItem(label: String, icon: Int, onClick: () -> Unit) = DropdownMenuItem(
    onClick = onClick,
    text = { Text(label) },
    shape = MenuDefaults.standaloneItemShape,
    leadingIcon = { Icon(painterResource(icon), contentDescription = null) },
)
