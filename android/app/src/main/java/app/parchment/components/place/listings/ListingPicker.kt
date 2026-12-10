package app.parchment.components.place.listings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.place.booking.ListingProviders
import app.parchment.lib.place.booking.VenuePages
import app.parchment.lib.units.formatDistance
import app.parchment.types.ListingSummary
import app.parchment.types.ProviderListing
import app.parchment.types.VenueProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val SEARCH_DEBOUNCE_MS = 300L

/** `ListingPicker.vue`: search the provider's listings near the place, paste its page, or say the place isn't there. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ListingPicker(
    placeId: String,
    placeName: String?,
    listing: ProviderListing,
    metric: Boolean,
    onDismiss: () -> Unit,
    onSaved: suspend () -> Unit,
) {
    val t = rememberTranslate()
    val container = LocalAppContainer.current
    val scope = rememberCoroutineScope()
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val provider = ListingProviders.name(listing.provider)
    val args = mapOf("provider" to provider)
    var query by remember { mutableStateOf(placeName.orEmpty()) }
    var pasted by remember { mutableStateOf("") }
    var candidates by remember { mutableStateOf(emptyList<ListingSummary>()) }
    var loading by remember { mutableStateOf(listing.searchable) }
    /** The id being saved, `""` for none. */
    var saving by remember { mutableStateOf<String?>(null) }
    val currentId = listing.listing?.id
    val cleared = listing.confirmed && currentId == null
    // The current listing stays pickable even when the search no longer returns it.
    val options = listing.listing?.takeIf { current -> candidates.none { it.id == current.id } }?.let { listOf(it) + candidates } ?: candidates
    val pastedId = VenueProvider.of(listing.provider)?.takeIf { pasted.isNotBlank() }?.let { VenuePages.parse(it, pasted) }
    val pasteInvalid = pasted.isNotBlank() && pastedId == null

    if (listing.searchable) {
        LaunchedEffect(query) {
            delay(SEARCH_DEBOUNCE_MS)
            loading = true
            candidates = try {
                container.listingsService.candidates(placeId, listing.provider, query)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
            loading = false
        }
    }

    fun choose(providerPlaceId: String?) {
        if (saving != null) return
        saving = providerPlaceId ?: ""
        scope.launch {
            try {
                container.listingsService.correct(placeId, listing.provider, providerPlaceId)
                container.historyStore.show(t("place.listings.saved"))
                sheet.hide()
                onDismiss()
                onSaved()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                container.historyStore.error(t("place.listings.failed"))
            } finally {
                saving = null
            }
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet) {
        Column(Modifier.navigationBarsPadding()) {
            Column(Modifier.padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(t("place.listings.pickerTitle", args), style = MaterialTheme.typography.titleLarge)
                Text(t("place.listings.pickerDescription"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (listing.searchable) {
                OutlinedTextField(
                    query,
                    { query = it },
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp),
                    placeholder = { Text(t("place.listings.search", args)) },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
                    singleLine = true,
                    shape = MaterialTheme.shapes.extraLarge,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                )
            }
            if (listing.acceptsUrl) {
                Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        pasted,
                        { pasted = it },
                        Modifier.weight(1f),
                        label = { Text(t("place.listings.pasteUrl", args)) },
                        singleLine = true,
                        isError = pasteInvalid,
                        supportingText = if (pasteInvalid) ({ Text(t("place.listings.invalidUrl", args)) }) else null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { pastedId?.let(::choose) }),
                    )
                    if (saving != null && saving == pastedId) Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { Progress() }
                    else TextButton(onClick = { pastedId?.let(::choose) }, enabled = pastedId != null) { Text(t("place.listings.save")) }
                }
            }
            LazyColumn(Modifier.padding(top = 8.dp)) {
                if (loading && options.isEmpty()) {
                    item { Box(Modifier.fillMaxWidth().heightIn(min = 56.dp), contentAlignment = Alignment.Center) { Progress() } }
                } else if (options.isEmpty() && listing.searchable && !listing.acceptsUrl) {
                    item { Text(t("place.listings.noCandidates"), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 24.dp, vertical = 14.dp)) }
                }
                items(options, key = { it.id }) { candidate ->
                    val detail = listOfNotNull(candidate.address?.takeIf { it.isNotEmpty() }, candidate.distance?.let { formatDistance(it, metric) })
                        .joinToString(" · ").takeIf { it.isNotEmpty() }
                    ChoiceRow(candidate.name ?: candidate.id, detail, checked = candidate.id == currentId, busy = saving == candidate.id) { choose(candidate.id) }
                }
                item(key = "none") {
                    ChoiceRow(t("place.listings.noneOption", args), null, checked = cleared, busy = saving == "") { choose(null) }
                }
            }
        }
    }
}

@Composable
private fun ChoiceRow(title: String, detail: String?, checked: Boolean, busy: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = if (detail == null) 48.dp else 56.dp).clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            detail?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        when {
            busy -> Progress()
            checked -> Icon(painterResource(R.drawable.ic_check), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun Progress() = CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
