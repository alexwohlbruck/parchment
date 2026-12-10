package app.parchment.components.place.listings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.place.booking.ListingProviders
import app.parchment.types.PermissionId
import app.parchment.types.Place
import app.parchment.types.ProviderListing
import kotlinx.coroutines.CancellationException

/** `PlaceListings.vue`: which business listing on each provider the place is matched to, for accounts that may correct it. */
@Composable
fun PlaceListings(place: Place, metric: Boolean, onSaved: suspend () -> Unit, modifier: Modifier = Modifier) {
    val container = LocalAppContainer.current
    val permissions by container.authStore.permissions.collectAsStateWithLifecycle()
    val placeId = ListingProviders.placeId(place.externalIds)?.takeIf { PermissionId.PLACES_LISTINGS_WRITE.id in permissions } ?: return
    val t = rememberTranslate()
    var listings by remember(placeId) { mutableStateOf(emptyList<ProviderListing>()) }
    var editing by remember(placeId) { mutableStateOf<ProviderListing?>(null) }
    var generation by remember(placeId) { mutableStateOf(0) }
    LaunchedEffect(placeId, generation) {
        listings = try {
            container.listingsService.listings(placeId)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            listings
        }
    }
    if (listings.isEmpty()) return

    OutlinedCard(modifier.fillMaxWidth()) {
        Column(Modifier.padding(vertical = 8.dp)) {
            Text(
                t("place.listings.title"),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).semantics { heading() },
            )
            listings.forEachIndexed { index, entry ->
                if (index > 0) HorizontalDivider(Modifier.padding(start = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                ListingRow(place, entry) { editing = entry }
            }
        }
    }
    editing?.let { entry ->
        ListingPicker(placeId, place.name?.value, entry, metric, onDismiss = { editing = null }) {
            generation++
            onSaved()
        }
    }
}

@Composable
private fun ListingRow(place: Place, entry: ProviderListing, onChange: () -> Unit) {
    val t = rememberTranslate()
    val listing = entry.listing
    val title = listing?.let { ListingProviders.title(it.id, it.name) ?: place.name?.value ?: it.id } ?: ListingProviders.name(entry.provider)
    val detail = if (listing != null) {
        listOfNotNull(ListingProviders.name(entry.provider), listing.address?.takeIf { it.isNotEmpty() }).joinToString(" · ")
    } else {
        t(if (entry.confirmed) "place.listings.notListed" else "place.listings.none")
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        TextButton(onClick = onChange) { Text(t("place.listings.change")) }
    }
}
