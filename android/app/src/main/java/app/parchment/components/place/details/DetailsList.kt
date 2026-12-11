package app.parchment.components.place.details

import app.parchment.components.ui.rememberChevronRotation
import app.parchment.components.ui.DisclosureContent
import android.text.format.DateFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.ui.LucideIcon
import app.parchment.lib.i18n.Translate
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.icons.kebabToPascal
import app.parchment.lib.place.formatClockTime
import app.parchment.lib.place.formatRawHours
import app.parchment.lib.place.getAddressDisplay
import app.parchment.lib.place.getAddressSecondary
import app.parchment.lib.place.getFullAddress
import app.parchment.lib.place.getLocalDayAndTime
import app.parchment.lib.place.getTimezoneDifference
import app.parchment.lib.place.getWifiStatus
import app.parchment.lib.place.parseCuisines
import app.parchment.lib.place.placeWebsites
import app.parchment.lib.place.websiteLabel
import app.parchment.lib.place.plusCode
import app.parchment.lib.safeHref
import app.parchment.types.DisplayChip
import app.parchment.types.OpeningHours
import app.parchment.types.OpeningTime
import app.parchment.types.Place
import java.text.DateFormat as JavaDateFormat
import java.time.Instant
import java.util.Date
import java.util.Locale
import kotlinx.serialization.json.booleanOrNull

private val ONE_LINE_HEIGHT = 56.dp
private val TWO_LINE_HEIGHT = 72.dp
private val ICON = 24.dp
private val SIDE = 16.dp

/** Where a disclosure's rows start: past the leading icon, aligned with the headline. */
private val NESTED_START = SIDE + ICON + 16.dp

/** What a row's long press offers: its copy value and confirmation, and its OpenStreetMap link. */
class RowActions(val copy: String? = null, val copiedMessage: String? = null, val osmUrl: String? = null)

/**
 * Where the details send the user: [openUrl] opens a website in the in-app browser, [openLink] hands `tel:`
 * and `mailto:` to the system, and [copy] puts text on the clipboard with a confirmation.
 */
class DetailHandlers(val openUrl: (String) -> Unit, val openLink: (String) -> Unit, val copy: (text: String, message: String) -> Unit)

/**
 * The web's `DetailsList` as Material list rows, Google Maps style: contact, food, then amenities (with the
 * server's display chips), each group divided from the next. Rows have a leading Material Symbol, the value as
 * headline and a label or detail as supporting text.
 */
@Composable
fun DetailsList(place: Place, handlers: DetailHandlers, onSearch: (DisplayChip) -> Unit, modifier: Modifier = Modifier) {
    val t = rememberTranslate()
    val osmUrl = place.sources.firstOrNull { it.id == "osm" }?.url?.takeIf { it.isNotEmpty() }
    val center = place.geometry?.value?.center
    val osmAtPoint = osmUrl?.let { url -> center?.let { "$url#map=19/${it.lat}/${it.lng}" } ?: url }
    val whatFreeWords = LocalAppContainer.current.whatFreeWords
    // Keyed on the point, so a result for the previous place is dropped.
    val what3words by produceState<String?>(null, center) {
        value = null
        value = center?.let { whatFreeWords.words(it.lat, it.lng) }?.let { "///$it" }
    }
    val groups = mutableListOf<@Composable () -> Unit>()

    val phone = place.contactInfo.phone?.value
    val email = place.contactInfo.email?.value
    val websites = placeWebsites(place)
    val hours = place.openingHours?.value
    val address = place.address?.value
    if (address != null || phone != null || websites.isNotEmpty() || email != null || hours != null) groups += {
        if (address != null) {
            val copy = RowActions(address.formatted ?: getFullAddress(address), stringResource(R.string.place__details__addressCopied), osmAtPoint)
            if (center != null) {
                val coordinates = String.format(Locale.US, "%.6f, %.6f", center.lat, center.lng)
                val code = plusCode(center.lat, center.lng)
                Disclosure(R.drawable.ic_location_on, getAddressDisplay(address), getAddressSecondary(address), copy, handlers) {
                    NestedRow(R.drawable.ic_language, coordinates, stringResource(R.string.place__details__coordinates), copyActions(coordinates, R.string.place__details__coordinates, osmAtPoint, t), handlers)
                    NestedRow(R.drawable.ic_add_location, code, stringResource(R.string.place__details__plusCode), copyActions(code, R.string.place__details__plusCode, osmAtPoint, t), handlers)
                    what3words?.let { words ->
                        NestedRow(R.drawable.ic_grid_3x3, words, stringResource(R.string.place__details__what3words), copyActions(words, R.string.place__details__what3words, osmAtPoint, t), handlers)
                    }
                }
            } else {
                DetailRow(R.drawable.ic_location_on, getAddressDisplay(address), getAddressSecondary(address), actions = copy, handlers = handlers)
            }
        }
        if (hours != null) HoursRow(place, hours, t, osmUrl, handlers)
        phone?.let { DetailRow(R.drawable.ic_call, it, link = "tel:$it", actions = copyActions(it, R.string.place__details__phoneNumber, osmUrl, t), handlers = handlers) }
        websites.forEach { url ->
            DetailRow(R.drawable.ic_public, websiteLabel(url), link = url, external = true, actions = copyActions(url, R.string.place__details__website, osmUrl, t), handlers = handlers)
        }
        email?.let { DetailRow(R.drawable.ic_mail, it, link = "mailto:$it", actions = copyActions(it, R.string.place__details__emailAddress, osmUrl, t), handlers = handlers) }
    }

    val cuisines = parseCuisines(place.amenities["cuisine"]?.value?.content).orEmpty()
    val diet = place.displayChips.orEmpty().filter { it.section == "diet" }
    if (cuisines.isNotEmpty() || diet.isNotEmpty()) groups += {
        if (cuisines.isNotEmpty()) DetailRow(R.drawable.ic_restaurant, cuisines.joinToString(", "), handlers = handlers)
        diet.forEach { ChipRow(it, onSearch) }
    }

    val chips = place.displayChips.orEmpty().filter { it.section == null }
    val amenities = amenityRows(place, t, osmAtPoint, handlers)
    if (chips.isNotEmpty() || amenities != null) groups += {
        chips.forEach { ChipRow(it, onSearch) }
        amenities?.invoke()
    }

    Column(modifier.fillMaxWidth()) {
        groups.forEachIndexed { i, group ->
            if (i > 0) HorizontalDivider(Modifier.padding(vertical = 4.dp))
            group()
        }
    }
}

@Composable
private fun copyActions(value: String, label: Int, osmUrl: String?, t: Translate) =
    RowActions(value, t("place.osmTags.copiedMessage", mapOf("label" to stringResource(label))), osmUrl)

/** A list row: leading symbol, headline and supporting text, [trailing] content, and a long-press menu. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DetailRow(
    icon: Int?,
    headline: String,
    supporting: String? = null,
    link: String? = null,
    external: Boolean = false,
    headlineColor: Color = Color.Unspecified,
    actions: RowActions? = null,
    handlers: DetailHandlers,
    onClick: (() -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    below: (@Composable () -> Unit)? = null,
) {
    val href = safeHref(link)
    var menuOpen by remember { mutableStateOf(false) }
    val hasMenu = actions != null && (actions.copy != null || actions.osmUrl != null)
    val tap = onClick ?: href?.let { { if (external) handlers.openUrl(it) else handlers.openLink(it) } }
    Box {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = if (supporting.isNullOrEmpty() && below == null) ONE_LINE_HEIGHT else TWO_LINE_HEIGHT)
                .then(
                    if (tap != null || hasMenu) {
                        Modifier.combinedClickable(onClick = { tap?.invoke() }, onLongClick = if (hasMenu) ({ menuOpen = true }) else null)
                    } else {
                        Modifier
                    },
                )
                .padding(horizontal = SIDE, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            when {
                leading != null -> Box(Modifier.size(ICON), contentAlignment = Alignment.Center) { leading() }
                icon != null -> Icon(painterResource(icon), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(ICON))
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    headline,
                    style = MaterialTheme.typography.bodyLarge,
                    color = when {
                        headlineColor != Color.Unspecified -> headlineColor
                        href != null -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = if (href != null) 1 else 3,
                    overflow = TextOverflow.Ellipsis,
                )
                supporting?.takeIf { it.isNotEmpty() }?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                below?.invoke()
            }
            trailing?.invoke()
        }
        if (actions != null) ActionsMenu(menuOpen, actions, handlers) { menuOpen = false }
    }
}

/** A row inside an expanded disclosure, indented to the headline. */
@Composable
private fun NestedRow(icon: Int, headline: String, supporting: String, actions: RowActions, handlers: DetailHandlers) {
    Box(Modifier.padding(start = ICON + 16.dp)) {
        DetailRow(icon, headline, supporting, actions = actions, handlers = handlers)
    }
}

/** A display chip as a row: its Lucide glyph and label, browsing places like it when it has a search. */
@Composable
private fun ChipRow(chip: DisplayChip, onSearch: (DisplayChip) -> Unit) {
    val negative = chip.sentiment == "negative"
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    DetailRow(
        icon = null,
        headline = chip.label,
        headlineColor = if (negative) color else MaterialTheme.colorScheme.onSurface,
        handlers = DetailHandlers({}, {}, { _, _ -> }),
        onClick = chip.searchId?.let { { onSearch(chip) } },
        leading = { LucideIcon(kebabToPascal(chip.icon), 20.dp, tint = color, fallback = "Info") },
    )
}

@Composable
private fun ActionsMenu(open: Boolean, actions: RowActions, handlers: DetailHandlers, onDismiss: () -> Unit) {
    DropdownMenu(expanded = open, onDismissRequest = onDismiss) {
        actions.copy?.let { value ->
            DropdownMenuItem(
                text = { Text(stringResource(R.string.general__copy)) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_content_copy), contentDescription = null) },
                onClick = {
                    onDismiss()
                    handlers.copy(value, actions.copiedMessage.orEmpty())
                },
            )
        }
        actions.osmUrl?.let { url ->
            DropdownMenuItem(
                text = { Text(stringResource(R.string.place__details__viewOnOpenStreetMap)) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_open_in_new), contentDescription = null) },
                onClick = {
                    onDismiss()
                    handlers.openUrl(url)
                },
            )
        }
    }
}

/** A row that expands its nested rows below it, with a rotating chevron at the end. */
@Composable
private fun Disclosure(
    icon: Int,
    headline: String,
    supporting: String?,
    actions: RowActions?,
    handlers: DetailHandlers,
    headlineColor: Color = Color.Unspecified,
    content: @Composable () -> Unit,
) {
    var open by rememberSaveable(headline) { mutableStateOf(false) }
    val rotation = rememberChevronRotation(open)
    Column {
        DetailRow(
            icon,
            headline,
            supporting,
            headlineColor = headlineColor,
            actions = actions,
            handlers = handlers,
            onClick = { open = !open },
            trailing = {
                Icon(
                    painterResource(R.drawable.ic_expand_more),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.rotate(rotation),
                )
            },
        )
        DisclosureContent(open) { Column { content() } }
    }
}

@Composable
private fun HoursRow(place: Place, hours: OpeningHours, t: Translate, osmUrl: String?, handlers: DetailHandlers) {
    val use24Hour = DateFormat.is24HourFormat(LocalContext.current)
    val today = getLocalDayAndTime(place.timezone).day
    val title = todaysHours(hours, today, t, use24Hour)
    val actions = RowActions(formatOpeningHours(hours, t).takeIf { it.isNotEmpty() }, stringResource(R.string.place__details__hoursCopied), osmUrl)
    if (hours.regularHours.isNotEmpty() && !hours.isPermanentlyClosed) {
        Disclosure(R.drawable.ic_schedule, title, stringResource(R.string.place__hours__seeHours), actions, handlers) {
            Column(Modifier.padding(start = NESTED_START, end = SIDE, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                for (day in 0..6) {
                    // Matches the web, which lists the first span of each day.
                    val slot = hours.regularHours.firstOrNull { it.day == day }
                    val isToday = day == today
                    val rowColor = if (isToday) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                    val weight = if (isToday) FontWeight.Bold else FontWeight.Normal
                    Row(Modifier.fillMaxWidth()) {
                        Text(t("place.hours.days.$day", emptyMap()), style = MaterialTheme.typography.bodyMedium, color = rowColor, fontWeight = weight, modifier = Modifier.weight(1f))
                        Text(
                            slot?.let { span(it, use24Hour) } ?: stringResource(R.string.place__hours__closed),
                            style = MaterialTheme.typography.bodyMedium,
                            color = rowColor,
                            fontWeight = weight,
                        )
                    }
                }
                getTimezoneDifference(place.timezone, use24Hour = use24Hour)?.let { notice ->
                    Text(
                        t("place.hours.localTimeNotice", mapOf("time" to notice.localTime, "zone" to notice.label)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    } else if (title.isNotEmpty()) {
        DetailRow(R.drawable.ic_schedule, title, actions = actions, handlers = handlers)
    }
}

private fun span(slot: OpeningTime, use24Hour: Boolean) =
    "${formatClockTime(slot.open, true, use24Hour = use24Hour)} – ${formatClockTime(slot.close, true, use24Hour = use24Hour)}"

/** The hours row's headline: today's hours on the place's clock (the header already says whether it's open). */
private fun todaysHours(hours: OpeningHours, today: Int, t: Translate, use24Hour: Boolean): String = when {
    hours.isPermanentlyClosed -> t("place.hours.permanentlyClosed", emptyMap())
    hours.isTemporarilyClosed -> t("place.hours.temporarilyClosed", emptyMap())
    hours.isOpen24x7 -> t("place.hours.open247", emptyMap())
    hours.regularHours.isEmpty() -> formatRawHours(hours)
    else -> hours.regularHours.filter { it.day == today }.takeIf { it.isNotEmpty() }?.joinToString(", ") { span(it, use24Hour) }
        ?: t("place.hours.closed", emptyMap())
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

/** The amenity rows the place's tags support, or null when there are none. */
private fun amenityRows(place: Place, t: Translate, osmUrl: String?, handlers: DetailHandlers): (@Composable () -> Unit)? {
    fun amenity(key: String) = place.amenities[key]?.value?.let { if (it.isString) it.content else it.booleanOrNull?.let { b -> if (b) "yes" else "no" } ?: it.content }
    val wifi = getWifiStatus(
        listOf("internet_access", "internet_access:ssid", "internet_access:fee", "internet_access:password").associateWith(::amenity),
    )
    val outdoorSeating = amenity("outdoor_seating") == "yes"
    val wheelchair = amenity("wheelchair")
    val smoking = amenity("smoking")
    val toilets = amenity("toilets")
    val wheelchairToilets = amenity("toilets:wheelchair")
    if (wifi == null && !outdoorSeating && wheelchair == null && smoking == null && toilets == null && wheelchairToilets == null) return null
    return {
        if (wifi != null) {
            DetailRow(
                R.drawable.ic_wifi,
                t(wifi.labelKey, emptyMap()),
                t("place.osmTags.labels.internet_access", emptyMap()),
                actions = RowActions(osmUrl = osmUrl),
                handlers = handlers,
                below = {
                    listOfNotNull(
                        wifi.ssid?.takeIf { it.isNotEmpty() }?.let { stringResource(R.string.place__osmTags__labels__internet_access_ssid) to it },
                        wifi.password?.takeIf { it.isNotEmpty() }?.let { stringResource(R.string.place__osmTags__labels__internet_access_password) to it },
                    ).forEach { (label, value) ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(value, style = MaterialTheme.typography.bodyMedium)
                            }
                            val message = t("place.osmTags.copiedMessage", mapOf("label" to label))
                            IconButton(onClick = { handlers.copy(value, message) }) {
                                Icon(painterResource(R.drawable.ic_content_copy), contentDescription = stringResource(R.string.general__copy), tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                },
            )
        }
        if (outdoorSeating) DetailRow(R.drawable.ic_deck, stringResource(R.string.place__details__outdoorSeating), handlers = handlers)
        wheelchair?.let {
            val yes = it == "yes"
            DetailRow(
                if (yes) R.drawable.ic_accessible else R.drawable.ic_not_accessible,
                stringResource(if (yes) R.string.place__details__wheelchairAccessible else R.string.place__details__notWheelchairAccessible),
                handlers = handlers,
            )
        }
        smoking?.let {
            val text = when (it) {
                "no" -> R.string.place__details__noSmoking
                "outside" -> R.string.place__details__smokingOutside
                else -> R.string.place__details__smokingAllowed
            }
            DetailRow(if (it == "no") R.drawable.ic_smoke_free else R.drawable.ic_smoking_rooms, stringResource(text), handlers = handlers)
        }
        if (toilets != null || wheelchairToilets != null) {
            val text = when {
                wheelchairToilets == "yes" -> R.string.place__details__wheelchairRestroom
                toilets == "yes" -> R.string.place__details__hasRestroom
                else -> R.string.place__details__noRestroom
            }
            DetailRow(R.drawable.ic_wc, stringResource(text), handlers = handlers)
        }
    }
}
