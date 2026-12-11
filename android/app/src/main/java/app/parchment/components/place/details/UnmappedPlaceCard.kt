package app.parchment.components.place.details

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.parchment.lib.i18n.t
import app.parchment.lib.place.UnmappedPlace

/**
 * `UnmappedPlaceCard.vue`: a place Ask found on the web that OpenStreetMap doesn't have yet. Add to map and Tell mappers
 * wait for OSM editing.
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
        }
    }
}
