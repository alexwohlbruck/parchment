package app.parchment.components.sharing

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.library.privacy.PrivacyConfirm
import app.parchment.components.library.privacy.PrivacySection
import app.parchment.components.library.privacy.PrivacySubject
import app.parchment.components.ui.Avatar
import app.parchment.components.ui.CompactListRow
import app.parchment.components.ui.SectionHeader
import app.parchment.components.ui.rememberStrings
import app.parchment.components.ui.t
import app.parchment.lib.identity.Handle
import app.parchment.lib.identity.friendDisplayName
import app.parchment.lib.identity.nameInitials
import app.parchment.lib.friends.matchingFriends
import app.parchment.router.LocalAppNavigator
import app.parchment.router.Route
import app.parchment.stores.identity.IdentityStatus
import app.parchment.stores.library.ShareProblem
import app.parchment.stores.library.ShareProblemException
import app.parchment.types.Collection
import app.parchment.types.CollectionRole
import app.parchment.types.Friendship
import app.parchment.types.OutgoingShare
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * `ShareDialog` as a Material full-screen dialog: add people by name or handle, the people with access and their
 * roles, the collection's privacy, then General access. Shares are refetched every time it opens.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShareSheet(collectionId: String, onDismiss: () -> Unit) {
    val container = LocalAppContainer.current
    val sharing = container.sharingStore
    val navigator = LocalAppNavigator.current
    val strings = rememberStrings()
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val collections by container.collectionsStore.collections.collectAsStateWithLifecycle()
    val friends by container.friendsStore.friends.collectAsStateWithLifecycle()
    val identity by container.identityStore.state.collectAsStateWithLifecycle()
    val me by container.authStore.me.collectAsStateWithLifecycle()
    val collection = collections.firstOrNull { it.id == collectionId } ?: return onDismiss()
    val query = rememberTextFieldState()
    var shares by remember { mutableStateOf<List<OutgoingShare>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var confirming by remember { mutableStateOf<String?>(null) }
    val owner = collection.role == null || collection.role == CollectionRole.OWNER

    fun report(problem: ShareProblemException) {
        val message = strings.t(problem.problem.key, mapOf("name" to problem.name))
        scope.launch {
            if (problem.problem != ShareProblem.IdentityRequired) return@launch run { snackbar.showSnackbar(message) }
            val result = snackbar.showSnackbar(message, actionLabel = strings.t("notifications.manageIdentity"), duration = SnackbarDuration.Long)
            if (result == SnackbarResult.ActionPerformed) {
                onDismiss()
                navigator.navigate(Route.Account("identity"))
            }
        }
    }

    suspend fun reload() {
        shares = try {
            sharing.shares(collection)
        } catch (e: ShareProblemException) {
            report(e)
            shares ?: emptyList()
        }
    }

    fun mutate(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: ShareProblemException) {
                report(e)
            }
            reload()
            busy = false
        }
    }

    LaunchedEffect(collectionId) {
        launch { container.friendsStore.refresh() }
        reload()
    }

    Dialog(onDismissRequest = { if (!busy) onDismiss() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Scaffold(
            topBar = {
                Column {
                    TopAppBar(
                        title = {
                            Text(
                                t("sharing.title", mapOf("name" to container.collectionsStore.displayName(collection))),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.semantics { contentDescription = strings.t("sharing.description") },
                            )
                        },
                        navigationIcon = {
                            IconButton(onClick = onDismiss, enabled = !busy) { Icon(painterResource(R.drawable.ic_close), contentDescription = t("general.close")) }
                        },
                        actions = { TextButton(onClick = onDismiss, enabled = !busy) { Text(t("general.done")) } },
                    )
                    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth()) else Spacer(Modifier.height(4.dp))
                }
            },
            snackbarHost = { SnackbarHost(snackbar) },
        ) { padding ->
            val text = query.text.toString()
            val matches = matchingFriends(friends, shares.orEmpty().map { it.recipientHandle }, text)
            LazyColumn(Modifier.fillMaxSize().padding(padding).imePadding(), contentPadding = PaddingValues(bottom = 24.dp)) {
                item {
                    OutlinedTextField(
                        state = query,
                        enabled = !busy,
                        placeholder = { Text(t("sharing.searchPlaceholder")) },
                        leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
                        lineLimits = TextFieldLineLimits.SingleLine,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
                if (text.isNotBlank()) {
                    if (matches.isEmpty()) item {
                        Text(
                            t("sharing.noFriendsMatch"),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        )
                    }
                    items(matches, key = { "friend:${it.friendHandle}" }) { friend ->
                        FriendRow(friend, enabled = !busy) {
                            mutate {
                                sharing.add(collection, friend)
                                query.clearText()
                            }
                        }
                    }
                }
                item { SectionHeader(t("sharing.peopleWithAccess")) }
                if (owner) item {
                    val name = me?.let { listOfNotNull(it.firstName, it.lastName).joinToString(" ").ifBlank { it.alias ?: "" } }.orEmpty()
                    CompactListRow(
                        leading = { Avatar(me?.picture, nameInitials(name).takeIf { name.isNotEmpty() }, size = 36.dp) },
                        headline = { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        supporting = { Text(identity.handle ?: t("sharing.owner.identityIncomplete"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        trailing = {
                            Text(
                                t("sharing.role.owner"),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(end = 12.dp),
                            )
                        },
                    )
                }
                val loaded = shares
                if (loaded == null) {
                    item {
                        Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(24.dp)) }
                    }
                } else {
                    items(loaded, key = { it.id }) { share ->
                        val friend = friends.firstOrNull { Handle.same(it.friendHandle, share.recipientHandle) }
                        ShareRow(
                            share,
                            friend,
                            enabled = owner && !busy,
                            onRole = { role -> mutate { sharing.changeRole(share, role) } },
                            onRemove = { mutate { sharing.remove(collection, share, loaded) } },
                        )
                    }
                }
                item {
                    PrivacySection(
                        scheme = collection.scheme,
                        hasIdentity = identity.status == IdentityStatus.Ready,
                        onSwitch = { confirming = it },
                        readonly = !owner,
                        enabled = !busy,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp),
                    )
                }
                if (owner) item { GeneralAccess(collection, busy, snackbar) { busy = it } }
            }
        }
    }
    confirming?.let { target ->
        PrivacyConfirm(PrivacySubject.Collection, target, onDismiss = { confirming = null }, onConfirm = {
            busy = true
            scope.launch {
                container.historyStore.show(strings.t("library.privacy.switching"))
                val switched = sharing.switchPrivacy(collection, target)
                busy = false
                if (switched != null) {
                    container.historyStore.show(strings.t("library.privacy.switched"))
                    onDismiss()
                } else {
                    container.historyStore.error(strings.t("library.privacy.switchFailed"))
                    snackbar.showSnackbar(strings.t("library.privacy.switchFailed"))
                }
            }
        })
    }
}

@Composable
private fun FriendRow(friend: Friendship, enabled: Boolean, onAdd: () -> Unit) {
    val name = friendDisplayName(friend)
    CompactListRow(
        onClick = onAdd.takeIf { enabled },
        leading = { Avatar(friend.friendPicture, nameInitials(name), size = 28.dp) },
        headline = { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supporting = { Text(friend.friendHandle, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        trailing = { TextButton(onClick = onAdd, enabled = enabled) { Text(t("sharing.addAction")) } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ShareRow(share: OutgoingShare, friend: Friendship?, enabled: Boolean, onRole: (String) -> Unit, onRemove: () -> Unit) {
    val name = friend?.let(::friendDisplayName) ?: Handle.alias(share.recipientHandle)
    var expanded by remember { mutableStateOf(false) }
    CompactListRow(
        leading = { Avatar(friend?.friendPicture, nameInitials(name), size = 36.dp) },
        headline = { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supporting = { Text(share.recipientHandle, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { if (enabled) expanded = it }) {
                    Row(
                        Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable, enabled).padding(start = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(t("sharing.role.${share.role}"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded)
                    }
                    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        for (role in listOf(CollectionRole.VIEWER, CollectionRole.EDITOR)) {
                            DropdownMenuItem(
                                text = { Text(t("sharing.role.$role")) },
                                trailingIcon = if (role == share.role) {
                                    { Icon(painterResource(R.drawable.ic_check), contentDescription = null) }
                                } else null,
                                onClick = {
                                    expanded = false
                                    if (role != share.role) onRole(role)
                                },
                                contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding,
                            )
                        }
                    }
                }
                if (enabled) {
                    IconButton(onClick = onRemove) {
                        Icon(painterResource(R.drawable.ic_person_remove), contentDescription = t("sharing.removeAction", mapOf("name" to name)))
                    }
                }
            }
        },
    )
}

/** Until 13h, a private collection's line about public links. */
@Composable
private fun GeneralAccess(collection: Collection, busy: Boolean, snackbar: SnackbarHostState, setBusy: (Boolean) -> Unit) {
    AnimatedVisibility(collection.isPrivate) {
        Text(
            t("sharing.generalAccess.privateHint"),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        )
    }
}
