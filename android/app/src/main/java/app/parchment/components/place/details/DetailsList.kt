package app.parchment.components.place.details

import android.text.format.DateFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.parchment.R
import app.parchment.components.map.layers.rememberTranslate
import app.parchment.components.place.header.coral500
import app.parchment.components.place.header.compass500
import app.parchment.components.place.header.forest500
import app.parchment.components.ui.LucideIcon
import app.parchment.lib.place.OpeningState
import app.parchment.lib.place.Translate
import app.parchment.lib.place.describeOpeningStatus
import app.parchment.lib.place.formatClockTime
import app.parchment.lib.place.formatRawHours
import app.parchment.lib.place.getAddressDisplay
import app.parchment.lib.place.getAddressSecondary
import app.parchment.lib.place.getFullAddress
import app.parchment.lib.place.getLocalDayAndTime
import app.parchment.lib.place.getTimezoneDifference
import app.parchment.lib.place.getWifiStatus
import app.parchment.lib.place.openingStatusLine
import app.parchment.lib.place.parseCuisines
import app.parchment.lib.place.placeWebsites
import app.parchment.lib.place.plusCode
import app.parchment.lib.place.resolveOpeningStatus
import app.parchment.lib.safeHref
import app.parchment.types.DisplayChip
import app.parchment.types.OpeningHours
import app.parchment.types.Place
import java.text.DateFormat as JavaDateFormat
import java.time.Instant
import java.util.Date
import java.util.Locale
import kotlinx.serialization.json.booleanOrNull

private val ROW_GAP = 12.dp
private val GLYPH = 16.dp

/** What a row's long press offers: its copy value and confirmation, and its OpenStreetMap link. */
class RowActions(val copy: String? = null, val copiedMessage: String? = null, val osmUrl: String? = null)

/**
 * Where the details send the user: [openUrl] opens a website in the in-app browser, [openLink] hands `tel:`
 * and `mailto:` to the system, and [copy] puts text on the clipboard with a confirmation.
 */
class DetailHandlers(val openUrl: (String) -> Unit, val openLink: (String) -> Unit, val copy: (text: String, message: String) -> Unit)

/** The web's `DetailsList`: contact, food and amenity cards. */
@Composable
fun DetailsList(place: Place, handlers: DetailHandlers, onSearch: (DisplayChip) -> Unit, modifier: Modifier = Modifier) {
    val t = rememberTranslate()
    val osmUrl = place.sources.firstOrNull { it.id == "osm" }?.url?.takeIf { it.isNotEmpty() }
    val center = place.geometry?.value?.center
    val mapAnchor = center?.let { "#map=19/${it.lat}/${it.lng}" }.orEmpty()
    val osmAtPoint = osmUrl?.let { it + mapAnchor }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val phone = place.contactInfo.phone?.value
        val email = place.contactInfo.email?.value
        val websites = placeWebsites(place)
        val hours = place.openingHours?.value
        val address = place.address?.value
        if (address != null || phone != null || websites.isNotEmpty() || email != null || hours != null) {
            DetailCard {
                if (address != null) {
                    val copy = RowActions(address.formatted ?: getFullAddress(address), stringResource(R.string.place_details_addressCopied), osmAtPoint)
                    if (center != null) {
                        val coordinates = String.format(Locale.US, "%.6f, %.6f", center.lat, center.lng)
                        val code = plusCode(center.lat, center.lng)
                        Disclosure("MapPin", getAddressDisplay(address), getAddressSecondary(address), copy, handlers) {
                            DetailRow("Globe", coordinates, actions = RowActions(coordinates, t("place.osmTags.copiedMessage", mapOf("label" to stringResource(R.string.place_details_coordinates))), osmAtPoint), handlers = handlers)
                            DetailRow("Plus", code, actions = RowActions(code, t("place.osmTags.copiedMessage", mapOf("label" to stringResource(R.string.place_details_plusCode))), osmAtPoint), handlers = handlers)
                        }
                    } else {
                        DetailRow("MapPin", getAddressDisplay(address), getAddressSecondary(address), actions = copy, handlers = handlers)
                    }
                }
                if (hours != null) HoursRow(place, hours, t, osmUrl, handlers)
                phone?.let { DetailRow("Phone", it, link = "tel:$it", actions = copyActions(it, R.string.place_details_phoneNumber, osmUrl, t), handlers = handlers) }
                websites.forEach { url ->
                    DetailRow("Link", url, link = url, external = true, actions = copyActions(url, R.string.place_details_website, osmUrl, t), handlers = handlers)
                }
                email?.let { DetailRow("Mail", it, link = "mailto:$it", actions = copyActions(it, R.string.place_details_emailAddress, osmUrl, t), handlers = handlers) }
            }
        }

        val cuisines = parseCuisines(place.amenities["cuisine"]?.value?.content).orEmpty()
        val diet = place.displayChips.orEmpty().filter { it.section == "diet" }
        if (cuisines.isNotEmpty() || diet.isNotEmpty()) DetailCard { FoodRows(cuisines, diet, onSearch) }

        AmenitiesCard(place, t, osmAtPoint, handlers)
    }
}

@Composable
private fun copyActions(value: String, label: Int, osmUrl: String?, t: Translate) =
    RowActions(value, t("place.osmTags.copiedMessage", mapOf("label" to stringResource(label))), osmUrl)

@Composable
private fun DetailCard(content: @Composable () -> Unit) {
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(ROW_GAP)) { content() }
    }
}

/** A row's glyph, text and long-press menu. A [link] opens on tap: in the in-app browser when [external]. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DetailRow(
    icon: String,
    title: String,
    subtitle: String? = null,
    link: String? = null,
    external: Boolean = false,
    titleColor: Color = Color.Unspecified,
    actions: RowActions? = null,
    handlers: DetailHandlers,
    content: (@Composable () -> Unit)? = null,
) {
    val href = safeHref(link)
    var menuOpen by remember { mutableStateOf(false) }
    val hasMenu = actions != null && (actions.copy != null || actions.osmUrl != null)
    Box {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(4.dp))
                .then(
                    if (href != null || hasMenu) {
                        Modifier.combinedClickable(
                            enabled = true,
                            onClick = { href?.let { if (external) handlers.openUrl(it) else handlers.openLink(it) } },
                            onLongClick = if (hasMenu) ({ menuOpen = true }) else null,
                        )
                    } else {
                        Modifier
                    },
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            LucideIcon(icon, GLYPH, tint = if (titleColor.isSpecified()) titleColor else MaterialTheme.colorScheme.onSurfaceVariant)
            Column(Modifier.weight(1f)) {
                content?.invoke() ?: Text(
                    title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = when {
                        titleColor.isSpecified() -> titleColor
                        href != null -> MaterialTheme.colorScheme.primary
                        else -> LocalContentColor.current
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                subtitle?.takeIf { it.isNotEmpty() }?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        if (actions != null) ActionsMenu(menuOpen, actions, handlers) { menuOpen = false }
    }
}

private fun Color.isSpecified() = this != Color.Unspecified

@Composable
private fun ActionsMenu(open: Boolean, actions: RowActions, handlers: DetailHandlers, onDismiss: () -> Unit) {
    DropdownMenu(expanded = open, onDismissRequest = onDismiss) {
        actions.copy?.let { value ->
            DropdownMenuItem(
                text = { Text(stringResource(R.string.general_copy)) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_content_copy), contentDescription = null) },
                onClick = {
                    onDismiss()
                    handlers.copy(value, actions.copiedMessage.orEmpty())
                },
            )
        }
        actions.osmUrl?.let { url ->
            DropdownMenuItem(
                text = { Text(stringResource(R.string.place_details_viewOnOpenStreetMap)) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_open_in_new), contentDescription = null) },
                onClick = {
                    onDismiss()
                    handlers.openUrl(url)
                },
            )
        }
    }
}

/** A row that expands into a muted inset panel, its chevron at the trailing end. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Disclosure(
    icon: String,
    title: String,
    subtitle: String?,
    actions: RowActions?,
    handlers: DetailHandlers,
    titleColor: Color = Color.Unspecified,
    content: @Composable () -> Unit,
) {
    var open by rememberSaveable(title) { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    val rotation by animateFloatAsState(if (open) 180f else 0f, label = "chevron")
    Column {
        Box {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(4.dp))
                    .combinedClickable(onClick = { open = !open }, onLongClick = actions?.let { { menuOpen = true } }),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                LucideIcon(icon, GLYPH, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = titleColor)
                    subtitle?.takeIf { it.isNotEmpty() }?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Icon(
                    painterResource(R.drawable.ic_expand_more),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp).rotate(rotation),
                )
            }
            if (actions != null) ActionsMenu(menuOpen, actions, handlers) { menuOpen = false }
        }
        AnimatedVisibility(open) {
            Column(
                Modifier
                    .padding(top = 12.dp)
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) { content() }
        }
    }
}

@Composable
private fun HoursRow(place: Place, hours: OpeningHours, t: Translate, osmUrl: String?, handlers: DetailHandlers) {
    val use24Hour = DateFormat.is24HourFormat(LocalContext.current)
    val status = resolveOpeningStatus(hours, place.timezone)
    val title = status?.let { openingStatusLine(describeOpeningStatus(it, t, use24Hour = use24Hour)) } ?: formatRawHours(hours)
    val color = when (status?.state) {
        OpeningState.Open, OpeningState.Open24x7 -> forest500
        OpeningState.OpensLater, OpeningState.TemporarilyClosed -> compass500
        OpeningState.Closed, OpeningState.PermanentlyClosed -> coral500
        null -> Color.Unspecified
    }
    val actions = RowActions(formatOpeningHours(hours, t).takeIf { it.isNotEmpty() }, stringResource(R.string.place_details_hoursCopied), osmUrl)
    if (hours.regularHours.isNotEmpty() && !hours.isPermanentlyClosed) {
        Disclosure("Clock", title, stringResource(R.string.place_hours_seeHours), actions, handlers, titleColor = color) {
            val today = getLocalDayAndTime(place.timezone).day
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) { for (day in 0..6) {
                // Matches the web, which lists the first span of each day.
                val slot = hours.regularHours.firstOrNull { it.day == day }
                val isToday = day == today
                val style = MaterialTheme.typography.bodyMedium
                val rowColor = if (isToday) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                val weight = if (isToday) FontWeight.Medium else FontWeight.Normal
                Row(Modifier.fillMaxWidth()) {
                    Text(t("place.hours.days.$day", emptyMap()), style = style, color = rowColor, fontWeight = weight, modifier = Modifier.weight(1f))
                    Text(
                        slot?.let { "${formatClockTime(it.open, false, use24Hour = use24Hour)} – ${formatClockTime(it.close, false, use24Hour = use24Hour)}" }
                            ?: stringResource(R.string.place_hours_closed),
                        style = style, color = rowColor, fontWeight = weight,
                    )
                }
            } }
            getTimezoneDifference(place.timezone, use24Hour = use24Hour)?.let { notice ->
                Text(
                    t("place.hours.localTimeNotice", mapOf("time" to notice.localTime, "zone" to notice.label)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    } else if (title.isNotEmpty()) {
        DetailRow("Clock", title, titleColor = color, actions = actions, handlers = handlers)
    }
}

/** The web's `formatOpeningHours`: the summary the hours row copies. */
private fun formatOpeningHours(hours: OpeningHours, t: Translate): String {
    val raw = hours.rawText ?: return ""
    return when {
        hours.isPermanentlyClosed -> t("place.hours.permanentlyClosed", emptyMap())
        hours.isTemporarilyClosed -> hours.nextOpenDate?.let {
            val date = runCatching { JavaDateFormat.getDateInstance(JavaDateFormat.SHORT).format(Date.from(Instant.parse(it))) }.getOrDefault(it)
            t("place.hours.temporarilyClosedUntil", mapOf("date" to date))
        } ?: t("place.hours.temporarilyClosed", emptyMap())
        hours.isOpen24x7 -> t("place.hours.open247", emptyMap())
        else -> raw.split(';').joinToString("\n")
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FoodRows(cuisines: List<String>, diet: List<DisplayChip>, onSearch: (DisplayChip) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (cuisines.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                LucideIcon("UtensilsCrossed", GLYPH, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    cuisines.forEach { cuisine ->
                        Text(
                            cuisine,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.1f), CircleShape)
                                .padding(horizontal = 10.dp, vertical = 2.dp),
                        )
                    }
                }
            }
        }
        if (diet.isNotEmpty()) {
            PlaceDisplayChips(diet, onSearch, Modifier.padding(start = if (cuisines.isNotEmpty()) GLYPH + 12.dp else 0.dp))
        }
    }
}

@Composable
private fun AmenitiesCard(place: Place, t: Translate, osmUrl: String?, handlers: DetailHandlers) {
    fun amenity(key: String) = place.amenities[key]?.value?.let { if (it.isString) it.content else it.booleanOrNull?.let { b -> if (b) "yes" else "no" } ?: it.content }
    val wifi = getWifiStatus(
        listOf("internet_access", "internet_access:ssid", "internet_access:fee", "internet_access:password").associateWith(::amenity),
    )
    val outdoorSeating = amenity("outdoor_seating") == "yes"
    val wheelchair = amenity("wheelchair")
    val smoking = amenity("smoking")
    val toilets = amenity("toilets")
    val wheelchairToilets = amenity("toilets:wheelchair")
    if (wifi == null && !outdoorSeating && wheelchair == null && smoking == null && toilets == null && wheelchairToilets == null) return
    DetailCard {
        if (wifi != null) {
            DetailRow("Wifi", "", actions = RowActions(osmUrl = osmUrl), handlers = handlers) {
                Text(t("place.osmTags.labels.internet_access", emptyMap()), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(t(wifi.labelKey, emptyMap()), style = MaterialTheme.typography.bodyMedium)
                listOfNotNull(
                    wifi.ssid?.takeIf { it.isNotEmpty() }?.let { stringResource(R.string.place_osmTags_labels_internet_access_ssid) to it },
                    wifi.password?.takeIf { it.isNotEmpty() }?.let { stringResource(R.string.place_osmTags_labels_internet_access_password) to it },
                ).forEach { (label, value) ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 32.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, modifier = Modifier.width(96.dp))
                        Text(value, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        val message = t("place.osmTags.copiedMessage", mapOf("label" to label))
                        IconButton(onClick = { handlers.copy(value, message) }, modifier = Modifier.size(32.dp)) {
                            CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant) {
                                Icon(painterResource(R.drawable.ic_content_copy), contentDescription = stringResource(R.string.general_copy), modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }
        if (outdoorSeating) DetailRow("Trees", stringResource(R.string.place_details_outdoorSeating), handlers = handlers)
        wheelchair?.let {
            DetailRow("Accessibility", stringResource(if (it == "yes") R.string.place_details_wheelchairAccessible else R.string.place_details_notWheelchairAccessible), handlers = handlers)
        }
        smoking?.let {
            val text = when (it) {
                "no" -> R.string.place_details_noSmoking
                "outside" -> R.string.place_details_smokingOutside
                else -> R.string.place_details_smokingAllowed
            }
            DetailRow("Cigarette", stringResource(text), handlers = handlers)
        }
        if (toilets != null || wheelchairToilets != null) {
            val text = when {
                wheelchairToilets == "yes" -> R.string.place_details_wheelchairRestroom
                toilets == "yes" -> R.string.place_details_hasRestroom
                else -> R.string.place_details_noRestroom
            }
            DetailRow("Toilet", stringResource(text), handlers = handlers)
        }
    }
}
