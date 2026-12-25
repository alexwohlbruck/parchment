package app.parchment.components.friends

import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.components.moderation.ContentActionsMenu
import app.parchment.lib.moderation.ReportTarget
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.settings.SettingsRow
import app.parchment.components.settings.SettingsSection
import app.parchment.components.ui.errorMessage
import app.parchment.components.ui.t
import app.parchment.types.FriendInvitation
import kotlinx.coroutines.launch

/** One direction of `FriendInvitations.vue`, titled with its count; failures toast the server's message and keep the row. */
fun LazyListScope.invitationGroup(incoming: Boolean, invitations: List<FriendInvitation>, ourDomain: String) {
    item(key = if (incoming) "incoming" else "outgoing") {
        InvitationGroup(incoming, invitations, ourDomain, Modifier.animateItem().padding(horizontal = 16.dp).padding(bottom = 16.dp))
    }
}

@Composable
private fun InvitationGroup(incoming: Boolean, all: List<FriendInvitation>, ourDomain: String, modifier: Modifier) {
    val container = LocalAppContainer.current
    val blocks by container.blocksStore.blocks.collectAsStateWithLifecycle()
    val reported by container.blocksStore.reported.collectAsStateWithLifecycle()
    val invitations = all.filterNot { incoming && container.blocksStore.isHidden(ReportTarget.user(it.fromHandle), blocks, reported) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val busy = remember { mutableStateMapOf<String, Boolean>() }
    val store = container.friendsStore
    fun act(invitation: FriendInvitation, work: suspend (FriendInvitation) -> Unit) {
        busy[invitation.id] = true
        scope.launch {
            try {
                work(invitation)
            } catch (e: Exception) {
                container.historyStore.error(errorMessage(e, context.resources))
            } finally {
                busy.remove(invitation.id)
            }
        }
    }
    val title = "${t(if (incoming) "friends.invitations.incoming" else "friends.invitations.outgoing")} · ${invitations.size}"
    val rows = if (invitations.isEmpty()) {
        listOf(SettingsRow(headline = t(if (incoming) "friends.invitations.noIncoming" else "friends.invitations.noOutgoing")))
    } else invitations.map { invitation ->
        val working = busy[invitation.id] == true
        handleRow(invitation.otherHandle, ourDomain, trailing = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (incoming) {
                    ContentActionsMenu(ReportTarget.user(invitation.fromHandle), t("moderation.reportUser", mapOf("name" to invitation.fromHandle)))
                    OutlinedIconButton(onClick = { act(invitation, store::reject) }, enabled = !working) {
                        Icon(painterResource(R.drawable.ic_close), contentDescription = t("friends.decline"), modifier = Modifier.size(20.dp))
                    }
                    Button(onClick = { act(invitation, store::accept) }, enabled = !working) { Text(t("friends.accept")) }
                } else {
                    FilledTonalButton(onClick = { act(invitation, store::cancel) }, enabled = !working) { Text(t("friends.cancel")) }
                }
            }
        })
    }
    SettingsSection(rows, modifier, title = title)
}
