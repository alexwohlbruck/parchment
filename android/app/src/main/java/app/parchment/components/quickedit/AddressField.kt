package app.parchment.components.quickedit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.parchment.LocalAppContainer
import app.parchment.components.ui.CompactListRow
import app.parchment.components.ui.LucideIcon
import app.parchment.lib.i18n.t
import app.parchment.lib.quickedit.AddressTags
import app.parchment.lib.quickedit.FieldWidget
import app.parchment.types.Coordinates
import app.parchment.types.Place
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * `AddressField.vue`: search for an address or take the pin's, either filling the `addr:` tags, with the fields themselves
 * once there's an address or on request.
 */
@Composable
fun AddressField(tags: Map<String, String>, point: Coordinates?, set: TagWriter) {
    val places = LocalAppContainer.current.placeService
    val scope = rememberCoroutineScope()
    var query by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf(emptyList<Place>()) }
    var searching by remember { mutableStateOf(false) }
    var locating by remember { mutableStateOf(false) }
    var manual by rememberSaveable { mutableStateOf(false) }
    val summary = AddressTags.summary(tags)
    val q = query.trim()

    fun apply(address: Map<String, String>) {
        if (address.isEmpty()) return
        address.forEach { (key, value) -> set(key, value) }
        query = ""
        results = emptyList()
    }

    LaunchedEffect(q) {
        if (q.length < 3) return@LaunchedEffect run { results = emptyList() }
        delay(300)
        searching = true
        try {
            results = runCatching { places.forwardGeocode(q, point, 5) }.getOrDefault(emptyList()).filter { AddressTags.isSuggestion(it.address?.value) }
        } finally {
            searching = false
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        OutlinedTextField(
            query, { query = it },
            Modifier.fillMaxWidth(),
            placeholder = { Text(summary.ifEmpty { t("quickEdit.address.searchPlaceholder") }, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            leadingIcon = { LucideIcon("Search", 18.dp) },
            trailingIcon = if (searching) ({ CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) }) else null,
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        )
        results.forEach { place ->
            CompactListRow(
                headline = { Text(AddressTags.line(place.address?.value).ifEmpty { place.name?.value.orEmpty() }, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                onClick = { apply(AddressTags.tags(place.address?.value)) },
                startPadding = 0.dp,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (point != null) {
                TextButton(
                    onClick = {
                        scope.launch {
                            locating = true
                            try {
                                runCatching { places.reverseGeocode(point) }.getOrNull()?.let { apply(AddressTags.tags(it.address?.value)) }
                            } finally {
                                locating = false
                            }
                        }
                    },
                    enabled = !locating,
                ) {
                    if (locating) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else LucideIcon("MapPin", 16.dp)
                    Text(t("quickEdit.address.usePin"), Modifier.padding(start = 6.dp))
                }
            }
            TextButton(onClick = { manual = !manual }) {
                LucideIcon("Pencil", 16.dp)
                Text(t("quickEdit.address.editManually"), Modifier.padding(start = 6.dp))
            }
        }
        if (manual || summary.isNotEmpty()) {
            val (housenumber, street, unit, city, postcode) = FieldWidget.addressKeys
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AddressPart(housenumber, tags, set, Modifier.weight(1f))
                AddressPart(street, tags, set, Modifier.weight(2f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AddressPart(unit, tags, set, Modifier.weight(1f))
                AddressPart(city, tags, set, Modifier.weight(1f))
                AddressPart(postcode, tags, set, Modifier.weight(1f), KeyboardType.Ascii)
            }
        }
    }
}

@Composable
private fun AddressPart(key: String, tags: Map<String, String>, set: TagWriter, modifier: Modifier, keyboard: KeyboardType = KeyboardType.Text) {
    OutlinedTextField(
        tags[key].orEmpty(), { set(key, it.ifEmpty { null }) },
        modifier,
        label = { Text(t("quickEdit.${key.replace("addr:", "address.")}"), maxLines = 1) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
    )
}
