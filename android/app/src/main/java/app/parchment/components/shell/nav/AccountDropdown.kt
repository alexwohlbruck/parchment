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
import androidx.compose.runtime.Composable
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
 * The account button and its menu: who is signed in, Settings, About, and Sign out. [anchor] replaces the avatar button,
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
    val records by LocalAppContainer.current.integrationsStore.records.collectAsStateWithLifecycle()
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
            val groups = if (user != null) 4 else 3
            val first = groups - 3
            if (user != null) {
                DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, groups)) {
                    AccountSummary(user, Modifier.padding(horizontal = 16.dp, vertical = 12.dp))
                }
                Spacer(Modifier.height(MenuDefaults.GroupSpacing))
            }
            DropdownMenuGroup(shapes = MenuDefaults.groupShape(first, groups)) {
                DropdownMenuItem(
                    onClick = {
                        expanded = false
                        onOpenSettings()
                    },
                    text = { Text(stringResource(R.string.settings__title)) },
                    shape = MenuDefaults.standaloneItemShape,
                    leadingIcon = { Icon(painterResource(R.drawable.ic_settings), contentDescription = null) },
                )
                if (IntegrationsStore.isFeedbackActive(records)) {
                    DropdownMenuItem(
                        onClick = {
                            expanded = false
                            feedback = true
                        },
                        text = { Text(stringResource(R.string.feedback__title)) },
                        shape = MenuDefaults.standaloneItemShape,
                        leadingIcon = { Icon(painterResource(R.drawable.ic_feedback), contentDescription = null) },
                    )
                }
            }
            Spacer(Modifier.height(MenuDefaults.GroupSpacing))
            DropdownMenuGroup(shapes = MenuDefaults.groupShape(first + 1, groups)) {
                DropdownMenuItem(
                    onClick = {
                        expanded = false
                        about.open.value = true
                    },
                    text = { Text(stringResource(R.string.about__title)) },
                    shape = MenuDefaults.standaloneItemShape,
                    leadingIcon = { Icon(painterResource(R.drawable.ic_info), contentDescription = null) },
                    supportingText = { Text("v${AppInfo.VERSION}") },
                )
            }
            Spacer(Modifier.height(MenuDefaults.GroupSpacing))
            DropdownMenuGroup(shapes = MenuDefaults.groupShape(first + 2, groups)) {
                val error = MaterialTheme.colorScheme.error
                DropdownMenuItem(
                    onClick = {
                        expanded = false
                        confirmSignOut = true
                    },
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
