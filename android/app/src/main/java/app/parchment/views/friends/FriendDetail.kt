package app.parchment.views.friends

import app.parchment.lib.watch.FriendArrival
import java.text.DateFormat
import java.util.Date
import androidx.compose.foundation.clickable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import app.parchment.components.friends.FriendLocationRequest
import app.parchment.components.friends.rememberFriendLocationRequest
import app.parchment.lib.friends.RequestAnswer
import app.parchment.lib.time.isoString
import app.parchment.router.LocalLaunchOptions
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.friends.BackgroundSharingLine
import app.parchment.components.friends.FriendSecurity
import app.parchment.components.friends.KeysChangedNotice
import app.parchment.components.friends.LocationDeniedNotice
import app.parchment.components.friends.PinsUnreadableNotice
import app.parchment.components.friends.RemoveFriendDialog
import app.parchment.components.friends.StatusDot
import app.parchment.components.friends.rememberShareActions
import app.parchment.components.friends.shareLocationRow
import app.parchment.components.friends.syncKeys
import app.parchment.components.location.rememberBackgroundLocationFlow
import app.parchment.components.settings.SettingsIcon
import app.parchment.components.settings.SettingsRow
import app.parchment.components.settings.SettingsSection
import app.parchment.components.ui.Avatar
import app.parchment.components.ui.PanelSwitch
import app.parchment.components.ui.copyText
import app.parchment.components.ui.t
import app.parchment.lib.friends.FriendLocation
import app.parchment.lib.friends.LocationFacts
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.identity.Handle
import app.parchment.lib.identity.KeyPinning
import app.parchment.lib.identity.friendDisplayName
import app.parchment.lib.identity.nameInitials
import app.parchment.lib.time.formatTimeAgo
import app.parchment.router.LocalAppNavigator
import app.parchment.router.LocalMapCanvasState
import app.parchment.router.Route
import app.parchment.stores.UnitSystem
import app.parchment.stores.friends.FriendPosition
import app.parchment.stores.friends.PinStatus
import app.parchment.types.AttributedValue
import app.parchment.types.Friendship
import app.parchment.types.Place
import java.time.Instant
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

private const val FRIEND_ZOOM = 15.0

private enum class FriendPanel(val depth: Int) { Card(0), Security(1) }

/** `FriendDetail.vue`, after Google Maps' person card: who they are, where they are, whether the user shares back, and whether their keys can still be trusted. */
@Composable
fun FriendDetail(route: Route.FriendDetail) {
    val container = LocalAppContainer.current
    val navigator = LocalAppNavigator.current
    val map = LocalMapCanvasState.current
    val friends by container.friendsStore.friends.collectAsStateWithLifecycle()
    val loaded by container.friendsStore.loaded.collectAsStateWithLifecycle()
    val positions by container.friendLocationsStore.positions.collectAsStateWithLifecycle()
    val identity by container.identityStore.state.collectAsStateWithLifecycle()
    val launch = LocalLaunchOptions.current
    val friend = friends.firstOrNull { Handle.same(it.friendHandle, route.handle) }
    val position = positions[Handle.canonical(route.handle)]
    var panel by remember { mutableStateOf(FriendPanel.Card) }
    var flown by remember { mutableStateOf(false) }
    val local = !Handle.isRemote(route.handle, identity.domain.orEmpty())
    val request = rememberFriendLocationRequest(
        route.handle, enabled = local,
        lastFixAt = { container.friendLocationsStore.position(route.handle)?.location?.timestamp?.toLong() },
        send = { reason ->
            if (container.friendsFixture) {
                val now = isoString(System.currentTimeMillis())
                RequestAnswer("fresh", requestedAt = now, expiresAt = now)
            } else container.locationSharingStore.request(route.handle, reason)
        },
    )
    LaunchedEffect(request) {
        if (container.friendsFixture && launch.requestFixture) {
            val now = System.currentTimeMillis()
            request?.showPending(RequestAnswer("requested", "fixture", isoString(now), isoString(now + 3_600_000)))
        }
    }
    DisposableEffect(route.handle) {
        container.friendLocationsStore.reveal(route.handle)
        onDispose { container.friendLocationsStore.conceal(route.handle) }
    }

    LaunchedEffect(route.handle) {
        container.friendsStore.loadAll()
        val current = container.friendsStore.byHandle(route.handle)
        if (current == null && container.friendsStore.loaded.value) return@LaunchedEffect navigator.replace(Route.Lookout)
        current?.let { container.friendKeyPinsStore.check(it) }
        coroutineScope {
            launch { container.locationSharingStore.refresh() }
            launch { container.friendLocationsStore.fetch() }
        }
    }
    LaunchedEffect(position != null, map.isStyleLoaded) {
        if (flown || !map.isStyleLoaded) return@LaunchedEffect
        position?.let {
            flown = true
            map.flyTo(it.location.coordinates, FRIEND_ZOOM)
        }
    }

    if (friend == null) {
        Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { if (!loaded) CircularProgressIndicator() }
        return
    }
    val safetyNumber = remember(identity.localSigningKey, friend.friendSigningKey) {
        val mine = identity.localSigningKey
        val theirs = friend.friendSigningKey
        if (mine != null && theirs != null) runCatching { KeyPinning.deriveSafetyNumber(mine, theirs) }.getOrNull()
        else if (container.friendsFixture) "444 897 942 606" else null
    }
    PanelSwitch(panel, FriendPanel::depth, onBack = { panel = FriendPanel.Card }.takeIf { panel != FriendPanel.Card }) { shown ->
        when (shown) {
            FriendPanel.Card -> FriendCard(friend, position, safetyNumber, request, onSecurity = { panel = FriendPanel.Security })
            FriendPanel.Security -> FriendSecurity(friend, safetyNumber)
        }
    }
}

@Composable
private fun FriendCard(friend: Friendship, position: FriendPosition?, safetyNumber: String?, request: FriendLocationRequest?, onSecurity: () -> Unit) {
    val container = LocalAppContainer.current
    val records by container.friendKeyPinsStore.records.collectAsStateWithLifecycle()
    val unreadable by container.friendKeyPinsStore.unreadable.collectAsStateWithLifecycle()
    val denied by container.locationSharingStore.locationDenied.collectAsStateWithLifecycle()
    val configs by container.locationSharingStore.configs.collectAsStateWithLifecycle()
    val tick by container.locationSharingStore.tick.collectAsStateWithLifecycle()
    val flow = rememberBackgroundLocationFlow()
    val actions = rememberShareActions(flow)
    val sharing = remember(configs, tick) { container.locationSharingStore.config(friend.friendHandle) != null }
    val updating = request?.isUpdating(tick) == true
    Column(
        Modifier.fillMaxSize()
            .pointerInput(request) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent(PointerEventPass.Initial)
                        request?.interact()
                    }
                }
            }
            .verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Hero(friend, position, tick, updating, onStatus = { request?.open() })
        if (records[Handle.canonical(friend.friendHandle)]?.status == PinStatus.Mismatch) KeysChangedNotice(friend, safetyNumber)
        if (unreadable) PinsUnreadableNotice()
        if (position != null && !(friend.locationOnRequest && updating)) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LocationBlock(position)
                if (friend.locationOnRequest) TheyllKnowLine(friend)
            }
        } else if (friend.locationOnRequest) {
            OnRequestBlock(friend, updating || request?.answered != true)
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SettingsSection(listOf(shareLocationRow(friend, actions, detailed = true)))
            if (sharing) BackgroundSharingLine(Modifier.padding(horizontal = 16.dp))
        }
        if (denied) LocationDeniedNotice()
        SettingsSection(
            listOf(
                SettingsRow(
                    headline = t("friends.e2ee.title"),
                    supporting = t("friends.e2ee.description"),
                    leading = { SettingsIcon(painterResource(R.drawable.ic_shield)) },
                    trailing = { Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null) },
                    onClick = onSecurity,
                ),
            ),
        )
    }
}

@Composable
private fun Hero(friend: Friendship, position: FriendPosition?, tick: Long, updating: Boolean, onStatus: () -> Unit) {
    val container = LocalAppContainer.current
    val navigator = LocalAppNavigator.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val translate = rememberTranslate()
    val syncingKeys by container.friendsStore.syncingKeys.collectAsStateWithLifecycle()
    var menu by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf(false) }
    val name = friendDisplayName(friend)
    val syncing = t("friends.detail.syncingKeys")
    val synced = t("friends.detail.keysSynced")
    val failed = t("friends.detail.syncFailed")
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Avatar(friend.friendPicture, nameInitials(name), size = 80.dp)
        Text(name, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(friend.friendHandle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            IconButton(onClick = { copyText(context, friend.friendHandle, friend.friendHandle) }) {
                Icon(painterResource(R.drawable.ic_content_copy), contentDescription = t("general.copy"), modifier = Modifier.size(18.dp))
            }
        }
        if (updating) {
            Row(
                Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape).padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                CircularProgressIndicator(Modifier.size(12.dp), strokeWidth = 1.5.dp)
                Text(t("friends.detail.updating"), style = MaterialTheme.typography.labelMedium)
            }
        } else position?.let { entry ->
            val sampled = entry.location.timestamp.toLong()
            val stale = FriendLocation.isStale(sampled, tick)
            Row(
                Modifier.clip(CircleShape).clickable(onClick = onStatus)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape).padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val label = t(if (stale) "friends.detail.lastSeen" else "friends.detail.recentlySeen")
                val ago = formatTimeAgo(Instant.ofEpochMilli(sampled), translate, Instant.ofEpochMilli(tick), absoluteAfterDays = Int.MAX_VALUE)
                StatusDot(stale)
                Text(listOf(label, ago).joinToString(" · "), style = MaterialTheme.typography.labelMedium)
            }
            FriendArrival.text(entry.location.arrival, name, tick, translate) {
                DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(it))
            }?.let { arrival ->
                Text(arrival, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(
                onClick = {
                    val point = position?.location?.coordinates ?: return@Button
                    val place = Place(id = "friend:${friend.friendHandle}", name = AttributedValue(name, "friend"), placeType = AttributedValue("friend", "friend"))
                    container.directionsStore.directionsTo(place, point)
                    navigator.navigate(Route.Directions(container.directionsStore.query()))
                },
                enabled = position != null,
                modifier = Modifier.weight(1f),
            ) {
                Icon(painterResource(R.drawable.ic_directions), contentDescription = null, modifier = Modifier.size(18.dp))
                Text(t("friends.detail.directions"), modifier = Modifier.padding(start = 8.dp))
            }
            Box {
                OutlinedIconButton(onClick = { menu = true }) { Icon(painterResource(R.drawable.ic_more_vert), contentDescription = t("general.more")) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text(t("friends.detail.syncKeys")) },
                        leadingIcon = { Icon(painterResource(R.drawable.ic_sync), contentDescription = null) },
                        enabled = !syncingKeys,
                        onClick = {
                            menu = false
                            syncKeys(container, scope, syncing, synced, failed)
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(t("friends.detail.removeFriend"), color = MaterialTheme.colorScheme.error) },
                        leadingIcon = { Icon(painterResource(R.drawable.ic_person_remove), contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                        onClick = {
                            menu = false
                            removing = true
                        },
                    )
                }
            }
        }
    }
    if (removing) RemoveFriendDialog(friend, onDismiss = { removing = false }) { navigator.replace(Route.Lookout) }
}

/** An on-request friend before their fix arrives: "Updating…", or that it isn't available, and that they'll know. */
@Composable
private fun OnRequestBlock(friend: Friendship, waiting: Boolean) {
    val name = friendDisplayName(friend)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SettingsSection(
            listOf(
                SettingsRow(
                    headline = if (waiting) t("friends.detail.updating") else t("friends.looks.unavailable", mapOf("name" to name)),
                    leading = {
                        if (waiting) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        else SettingsIcon(painterResource(R.drawable.ic_visibility_off))
                    },
                ),
            ),
        )
        TheyllKnowLine(friend)
    }
}

@Composable
private fun TheyllKnowLine(friend: Friendship) {
    Text(
        t("friends.looks.theyllKnow", mapOf("name" to friendDisplayName(friend))),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp),
    )
}

/** Coordinates, then accuracy, altitude, speed, heading and battery, each only when known. */
@Composable
private fun LocationBlock(position: FriendPosition) {
    val container = LocalAppContainer.current
    val translate = rememberTranslate()
    val units by container.appStore.unitSystem.collectAsStateWithLifecycle()
    val data = position.location
    val facts = remember(data, units) { LocationFacts.rows(data, units == UnitSystem.Imperial, translate) }
    SettingsSection(
        listOf(
            SettingsRow(
                headline = "%.5f, %.5f".format(java.util.Locale.ROOT, data.lat, data.lng),
                leading = { SettingsIcon(painterResource(R.drawable.ic_location_on)) },
                caption = if (facts.isEmpty()) null else {
                    {
                        FlowRow(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            facts.forEach { fact ->
                                Row(Modifier.width(132.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(fact.label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    fact.charging?.let { charging ->
                                        Icon(
                                            painterResource(if (charging) R.drawable.ic_battery_charging_full else R.drawable.ic_battery_full),
                                            contentDescription = null,
                                            modifier = Modifier.size(14.dp),
                                        )
                                    }
                                    Text(fact.value, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                },
            ),
        ),
    )
}
