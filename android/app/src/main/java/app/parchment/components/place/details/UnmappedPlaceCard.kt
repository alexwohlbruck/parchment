package app.parchment.components.place.details

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.parchment.components.osm.rememberOsmConnected
import app.parchment.components.ui.LucideIcon
import app.parchment.lib.i18n.t
import app.parchment.lib.place.UnmappedPlace
import app.parchment.router.LocalAppNavigator

/**
 * `UnmappedPlaceCard.vue`: a place Ask found on the web that OpenStreetMap doesn't have yet, with the ways to put it there:
 * add it (or update what it replaced) and tell mappers.
 */
@Composable
fun UnmappedPlaceCard(unmapped: UnmappedPlace, modifier: Modifier = Modifier) {
    OutlinedCard(modifier.fillMaxWidth(), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), colors = CardDefaults.outlinedCardColors()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(t(if (unmapped.opensSoon) "place.unmapped.opensSoonTitle" else "place.unmapped.title"), style = MaterialTheme.typography.titleSmall)
            Text(
                unmapped.former?.let { t("place.unmapped.replacesDescription", mapOf("site" to unmapped.site, "former" to it)) }
                    ?: t("place.unmapped.description", mapOf("site" to unmapped.site)),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val navigator = LocalAppNavigator.current
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { navigator.navigate(unmapped.addRoute) }) {
                    LucideIcon("MapPinPlus", 18.dp)
                    Text(t(if (unmapped.replaces != null) "place.unmapped.update" else "place.unmapped.add"), Modifier.padding(start = 8.dp))
                }
                TextButton(onClick = { navigator.navigate(unmapped.noteRoute) }) {
                    LucideIcon("MessageSquarePlus", 18.dp)
                    Text(t("place.unmapped.note"), Modifier.padding(start = 8.dp))
                }
            }
            if (rememberOsmConnected()) {
                Text(t("place.unmapped.autoNote"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
