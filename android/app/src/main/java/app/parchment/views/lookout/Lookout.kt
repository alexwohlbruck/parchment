package app.parchment.views.lookout

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Badge
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.friends.AddFriendSheet
import app.parchment.components.friends.EncryptedNotice
import app.parchment.components.friends.LocationDeniedNotice
import app.parchment.components.friends.PinsUnreadableNotice
import app.parchment.components.friends.RemoveFriendDialog
import app.parchment.components.friends.SharingFooter
import app.parchment.components.friends.friendRow
import app.parchment.components.friends.invitationGroup
import app.parchment.components.friends.rememberShareActions
import app.parchment.components.friends.shareLocationRow
import app.parchment.components.friends.syncKeys
import app.parchment.components.identity.RecoveryWordsDialog
import app.parchment.components.identity.RecoveryWordsMode
import app.parchment.components.location.rememberBackgroundLocationFlow
import app.parchment.components.settings.SettingsSection
import app.parchment.components.sheet.SheetHeader
import app.parchment.components.ui.EmptyState
import app.parchment.components.ui.rememberSharedAxisX
import app.parchment.components.ui.t
import app.parchment.components.devices.DeviceList
import app.parchment.components.devices.DeviceOfferCard
import app.parchment.components.friends.NotifyOnLookSection
import app.parchment.components.vehicles.TrackerList
import app.parchment.lib.devices.Devices
import app.parchment.router.LocalAppNavigator
import app.parchment.router.LocalLaunchOptions
import app.parchment.router.Route
import app.parchment.stores.identity.IdentityStatus
import app.parchment.types.Friendship
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

enum class LookoutTab(val id: String) { Friends("friends"), Devices("devices"), Trackers("trackers"), Invitations("invitations") }

/** `Lookout.vue`: friends who share their location, the user's trackers, and the invitations between friends. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Lookout(route: Route) {
    val container = LocalAppContainer.current
    val launch = LocalLaunchOptions.current
    val friends = container.friendsStore
    val identity by container.identityStore.state.collectAsStateWithLifecycle()
    val permissions by container.authStore.permissions.collectAsStateWithLifecycle()
    val invitations by friends.invitations.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(LookoutTab.entries.find { it.id == launch.lookoutTab } ?: LookoutTab.Friends) }
    var adding by remember { mutableStateOf(false) }
    var identityFlow by remember { mutableStateOf<RecoveryWordsMode?>(null) }
    val canRead = remember(permissions) { container.canReadSocial() }
    val ready = container.friendsFixture || identity.status == IdentityStatus.Ready
    val pending = invitations.count { it.isIncoming }
    val openIdentity = { identityFlow = if (identity.status == IdentityStatus.NeedsRestore) RecoveryWordsMode.Import else RecoveryWordsMode.Setup }

    LaunchedEffect(ready, canRead) {
        if (!ready || !canRead) return@LaunchedEffect
        friends.loadAll()
        container.friendLocationsStore.hydrate()
    }

    Column(Modifier.fillMaxSize()) {
        SheetHeader(t("lookout.title")) {
            if (tab == LookoutTab.Friends && canRead) {
                IconButton(onClick = { if (ready) adding = true else openIdentity() }) {
                    Icon(painterResource(R.drawable.ic_person_add), contentDescription = t("friends.addFriend"))
                }
            }
        }
        PrimaryScrollableTabRow(selectedTabIndex = tab.ordinal, containerColor = Color.Transparent, edgePadding = 8.dp) {
            LookoutTab.entries.forEach { entry ->
                Tab(
                    selected = entry == tab,
                    onClick = { tab = entry },
                    text = {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(t("lookout.tabs.${entry.id}"), maxLines = 1)
                            if (entry == LookoutTab.Invitations && pending > 0 && canRead) Badge { Text("$pending") }
                        }
                    },
                )
            }
        }
        val axis = rememberSharedAxisX()
        AnimatedContent(tab, transitionSpec = { axis.between(ahead = targetState.ordinal > initialState.ordinal) }, label = "lookout-tab", modifier = Modifier.weight(1f)) { shown ->
            when {
                shown == LookoutTab.Trackers -> TrackerList()
                !canRead -> UpgradeMessage()
                shown == LookoutTab.Devices -> DeviceList()
                shown == LookoutTab.Friends -> FriendsTab(ready, identity.status == IdentityStatus.NeedsRestore, openIdentity) { adding = true }
                else -> InvitationsTab(ready, identity.domain.orEmpty())
            }
        }
    }
    if (adding) AddFriendSheet { adding = false }
    identityFlow?.let { mode ->
        RecoveryWordsDialog(mode) {
            identityFlow = null
            container.scope.launch { friends.loadAll() }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Refreshable(content: LazyListScope.() -> Unit) {
    val container = LocalAppContainer.current
    val scope = rememberCoroutineScope()
    var refreshing by remember { mutableStateOf(false) }
    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = {
            refreshing = true
            scope.launch {
                coroutineScope {
                    launch { container.friendsStore.loadAll() }
                    launch { container.locationSharingStore.refresh() }
                    launch { container.friendLocationsStore.fetch() }
                    launch { container.vehiclesStore.refresh() }
                }
                refreshing = false
            }
        },
        modifier = Modifier.fillMaxSize(),
    ) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp), content = content)
    }
}

@Composable
private fun FriendsTab(ready: Boolean, needsRestore: Boolean, openIdentity: () -> Unit, onAdd: () -> Unit) {
    val container = LocalAppContainer.current
    val navigator = LocalAppNavigator.current
    val scope = rememberCoroutineScope()
    val list by container.friendsStore.friends.collectAsStateWithLifecycle()
    val loading by container.friendsStore.isLoading.collectAsStateWithLifecycle()
    val positions by container.friendLocationsStore.positions.collectAsStateWithLifecycle()
    val configs by container.locationSharingStore.configs.collectAsStateWithLifecycle()
    val tick by container.locationSharingStore.tick.collectAsStateWithLifecycle()
    val denied by container.locationSharingStore.locationDenied.collectAsStateWithLifecycle()
    val unreadable by container.friendKeyPinsStore.unreadable.collectAsStateWithLifecycle()
    val flow = rememberBackgroundLocationFlow()
    val actions = rememberShareActions(flow)
    var removing by remember { mutableStateOf<Friendship?>(null) }
    val activeCount = remember(configs, tick) { container.locationSharingStore.active().size }
    val devices by container.devicesStore.devices.collectAsStateWithLifecycle()
    val offer = Devices.offer(devices, activeCount > 0, tick)
    val syncing = t("friends.detail.syncingKeys")
    val synced = t("friends.detail.keysSynced")
    val syncFailed = t("friends.detail.syncFailed")

    when {
        !ready -> EmptyState(
            title = t(if (needsRestore) "friends.identity.restoreIdentityDescription" else "friends.empty.setupRequired"),
            description = null,
            action = t(if (needsRestore) "friends.identity.restoreIdentity" else "friends.identity.setupButton") to openIdentity,
        ) { Icon(painterResource(R.drawable.ic_group), contentDescription = null, modifier = Modifier.size(32.dp)) }
        list.isEmpty() && loading -> Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        list.isEmpty() -> Column(Modifier.fillMaxWidth().padding(vertical = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(painterResource(R.drawable.ic_group), contentDescription = null, modifier = Modifier.size(32.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(t("friends.empty.title"), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp, bottom = 16.dp))
            Button(onClick = onAdd) { Text(t("friends.addFirstFriend")) }
        }
        else -> Refreshable {
            if (unreadable) item(key = "pins") { Box(Modifier.padding(horizontal = 16.dp).padding(bottom = 12.dp)) { PinsUnreadableNotice() } }
            if (denied) item(key = "denied") { Box(Modifier.padding(horizontal = 16.dp).padding(bottom = 12.dp)) { LocationDeniedNotice() } }
            if (offer != null) item(key = "offer") { DeviceOfferCard(offer, Modifier.padding(horizontal = 16.dp).padding(bottom = 12.dp)) }
            items(list, key = { it.id }) { friend ->
                SettingsSection(
                    listOf(
                        friendRow(
                            friend, positions[app.parchment.lib.identity.Handle.canonical(friend.friendHandle)], tick,
                            onOpen = { navigator.navigate(Route.FriendDetail(friend.friendHandle)) },
                            onSyncKeys = { syncKeys(container, scope, syncing, synced, syncFailed) },
                            onRemove = { removing = friend },
                        ),
                        shareLocationRow(friend, actions),
                    ),
                    Modifier.animateItem().padding(horizontal = 16.dp).padding(bottom = 12.dp),
                )
            }
            if (activeCount > 0) {
                item(key = "sharing") {
                    Column(Modifier.animateItem()) {
                        SharingFooter(activeCount) { scope.launch { container.locationSharingStore.stopAll() } }
                        Box(Modifier.padding(horizontal = 16.dp).padding(top = 8.dp)) { NotifyOnLookSection() }
                        Box(Modifier.padding(horizontal = 16.dp).padding(top = 12.dp)) { EncryptedNotice() }
                    }
                }
            }
        }
    }
    removing?.let { friend -> RemoveFriendDialog(friend, onDismiss = { removing = null }) }
}

@Composable
private fun InvitationsTab(ready: Boolean, ourDomain: String) {
    val container = LocalAppContainer.current
    val invitations by container.friendsStore.invitations.collectAsStateWithLifecycle()
    val loading by container.friendsStore.isLoading.collectAsStateWithLifecycle()
    LaunchedEffect(ready) { if (ready) container.friendsStore.loadInvitations() }
    when {
        !ready -> EmptyState(t("friends.identity.setupInvitations"), null) { Icon(painterResource(R.drawable.ic_inbox), contentDescription = null, modifier = Modifier.size(32.dp)) }
        invitations.isEmpty() && loading -> Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        invitations.isEmpty() -> EmptyState(t("friends.invitations.noPending"), null) { Icon(painterResource(R.drawable.ic_inbox), contentDescription = null, modifier = Modifier.size(32.dp)) }
        else -> Refreshable {
            invitationGroup(true, invitations.filter { it.isIncoming }, ourDomain)
            invitationGroup(false, invitations.filter { !it.isIncoming }, ourDomain)
        }
    }
}

/** The web's `UpgradeBanner`, without a purchase button until the apps have billing. */
@Composable
private fun UpgradeMessage() {
    val tier = t("settings.billing.plan.basic")
    EmptyState(t("subscription.upgradeBanner.title", mapOf("tier" to tier)), t("subscription.upgradeBanner.description", mapOf("tier" to tier))) {
        Icon(painterResource(R.drawable.ic_lock), contentDescription = null, modifier = Modifier.size(32.dp), tint = LocalContentColor.current)
    }
}
