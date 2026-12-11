package app.parchment.components.place.booking

import android.text.format.DateFormat
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.lib.i18n.Translate
import app.parchment.lib.i18n.appLocaleTag
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.place.booking.BookingBrand
import app.parchment.lib.place.booking.BookingKind
import app.parchment.lib.place.booking.ListingProviders
import app.parchment.lib.place.booking.PlaceBookingLinks
import app.parchment.lib.place.booking.PlaceBookingLinks.Provider
import app.parchment.lib.place.booking.PlaceStay
import app.parchment.lib.web.WebLink
import app.parchment.services.place.BookingService
import app.parchment.types.BookingVenues
import app.parchment.types.Place
import app.parchment.types.PlaceActionKind
import app.parchment.types.StayOffers
import app.parchment.types.actions
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CancellationException

/** Where captions and the plan chips start: level with the rows' titles. */
internal val CAPTION_INSET = ROW_SIDE + 24.dp + 16.dp

/** A request's answer: still loading, or loaded (null when it failed or matched nothing). */
private data class Loaded<T>(val loading: Boolean, val value: T?)

/**
 * `PlaceBooking.vue`: how to book the place for the chosen plan, hotel prices for a stay, and where to order delivery,
 * in an outlined card. Draws nothing when the place can't be booked and has no delivery.
 */
@Composable
fun PlaceBooking(place: Place, openUrl: (String) -> Unit, modifier: Modifier = Modifier) {
    val t = rememberTranslate()
    val service = LocalAppContainer.current.bookingService
    val tags = place.tags.orEmpty()
    val placeId = ListingProviders.placeId(place.externalIds)
    val actions = place.actions
    var party by rememberSaveable(place.id) { mutableStateOf(2) }
    var day by rememberSaveable(place.id) { mutableStateOf(PlaceStay.defaultPlan().day) }
    var nights by rememberSaveable(place.id) { mutableStateOf(1) }
    val plan = PlaceStay.Plan(party, day, nights)

    val venuesQuery = placeId.takeIf { BookingKind.isDining(tags) || BookingKind.isLodging(tags) }
    val venues by produceState(Loaded<BookingVenues>(venuesQuery != null, null), venuesQuery) {
        value = Loaded(venuesQuery != null, null)
        if (venuesQuery != null) value = Loaded(false, request { service.venues(venuesQuery) })
    }
    val knownElsewhere = venues.value?.venues.orEmpty().isNotEmpty() || actions.any { it.kind == PlaceActionKind.Reservation }
    val kind = BookingKind.effective(tags, knownElsewhere)

    val locale = appLocaleTag(LocalConfiguration.current.locales[0])
    val stayQuery = placeId?.takeIf { kind == BookingKind.Stay }?.let {
        val market = PlaceStay.guestMarket(locale)
        BookingService.StayQuery(it, plan.day, PlaceStay.addNights(plan.day, plan.nights), plan.party, market.currency, market.nationality)
    }
    val offers by produceState(Loaded<StayOffers>(stayQuery != null, null), stayQuery) {
        value = Loaded(stayQuery != null, null)
        if (stayQuery != null) value = Loaded(false, request { service.stayOffers(stayQuery) })
    }

    val address = place.address?.value
    val target = PlaceBookingLinks.Target(
        name = place.name?.value.orEmpty(), tags = tags, center = place.geometry?.value?.center,
        locality = address?.locality, region = address?.region, countryCode = address?.countryCode,
        plan = PlaceStay.venuePlan(plan), venues = venues.value?.venues.orEmpty(), unlisted = venues.value?.unlisted.orEmpty(),
        actions = actions, kind = kind,
    )
    val links = PlaceBookingLinks.links(target)
    val delivery = PlaceBookingLinks.deliveryLinks(actions)
    val booking = kind != null && links.isNotEmpty()
    if (!booking && delivery.isEmpty()) return

    val priced = offers.value?.offers.orEmpty().isNotEmpty()
    val comparing = priced || offers.loading
    val labels = PlanLabels(t, kind, Locale.forLanguageTag(locale))

    OutlinedCard(modifier.fillMaxWidth()) {
        Column(Modifier.padding(vertical = 8.dp)) {
            Header(kind, tags, comparing, t)
            if (kind != BookingKind.Ahead && links.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = CAPTION_INSET, end = ROW_SIDE),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PlanChip(labels.day(day), PlaceStay.upcomingDays(), day, labels::day) { day = it }
                    if (kind == BookingKind.Stay) PlanChip(labels.nights(nights), PlaceStay.stayNights, nights, labels::nights) { nights = it }
                    PlanChip(labels.party(party), PlaceStay.partySizes, party, labels::party) { party = it }
                }
            }
            if (booking && !comparing && !venues.loading && links.any { it.search }) Caption(t("place.booking.notLinked"))
            when {
                comparing -> {
                    StayPrices(offers.value, offers.loading, nights, openUrl)
                    if (priced) {
                        BookingRow(t("place.booking.offers.moreOnGoogleHotels"), { openUrl(PlaceBookingLinks.googleHotelsSearchUrl(target)) }, {
                            BookingLogo(BookingBrand.named("googleHotels"))
                        })
                    }
                }
                venues.loading -> repeat(2) { BookingRowSkeleton() }
                else -> {
                    if (booking) links.forEach { LinkRow(it, kind, plan, labels, openUrl) }
                    delivery.forEachIndexed { index, link ->
                        if (index == 0 && booking) Caption(t("place.booking.delivery"))
                        BookingRow(link.name, { openUrl(link.url) }, { BookingLogo(BookingBrand.named(link.brand), name = link.name) })
                    }
                }
            }
        }
    }
}

private suspend fun <T> request(block: suspend () -> T): T? = try {
    block()
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    null
}

@Composable
private fun Header(kind: BookingKind?, tags: Map<String, String>, comparing: Boolean, t: Translate) {
    val title = when {
        comparing -> t("place.booking.offers.title")
        kind != null -> t("place.booking.title.${kind.key}")
        else -> t("place.booking.delivery")
    }
    // "Takes reservations" only repeats the title; a stronger policy is worth saying.
    val subtitle = when {
        comparing -> t("place.booking.offers.subtitle")
        kind == BookingKind.Stay -> null
        else -> BookingKind.policy(tags)?.takeIf { it != BookingKind.Policy.Yes }?.let { t("place.booking.policy.${it.key}") }
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = ROW_SIDE, vertical = 8.dp).semantics(mergeDescendants = true) { heading() },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val icon = when (kind) {
            null -> R.drawable.ic_shopping_bag
            BookingKind.Stay -> R.drawable.ic_bed
            else -> R.drawable.ic_event_available
        }
        Icon(painterResource(icon), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(24.dp))
        Column(Modifier.padding(start = 16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

/** A sub-label inside the card, level with the rows' titles. */
@Composable
internal fun Caption(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = CAPTION_INSET, end = ROW_SIDE, top = 8.dp, bottom = 4.dp),
    )
}

@Composable
private fun <T> PlanChip(label: String, options: List<T>, selected: T, optionLabel: (T) -> String, onSelect: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        FilterChip(
            selected = false,
            onClick = { open = true },
            label = { Text(label) },
            trailingIcon = { Icon(painterResource(R.drawable.ic_expand_more), contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) },
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(optionLabel(option)) },
                    onClick = {
                        open = false
                        onSelect(option)
                    },
                    trailingIcon = if (option == selected) {
                        { Icon(painterResource(R.drawable.ic_check), contentDescription = null) }
                    } else {
                        null
                    },
                )
            }
        }
    }
}

/** The plan chips' and detail lines' wording. */
private class PlanLabels(private val t: Translate, private val kind: BookingKind?, private val locale: Locale) {
    private val dates = DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "EEEMMMd"), locale)

    fun party(n: Int) = t.plural(if (kind == BookingKind.Stay) "place.booking.guests" else "place.booking.party", n)

    fun nights(n: Int) = t.plural("place.booking.nights", n)

    private fun date(day: String) = runCatching { LocalDate.parse(day).format(dates) }.getOrDefault(day)

    fun day(day: String): String {
        val label = kind?.let { PlaceStay.dayLabel(day, it) } ?: return date(day)
        return t("place.booking.day.${label.key}")
    }

    fun `when`(day: String): String {
        val label = kind?.let { PlaceStay.dayLabel(day, it) } ?: return t("place.booking.when.date", mapOf("date" to date(day)))
        return t("place.booking.when.${label.key}")
    }
}

@Composable
private fun LinkRow(link: PlaceBookingLinks.Link, kind: BookingKind?, plan: PlaceStay.Plan, labels: PlanLabels, openUrl: (String) -> Unit) {
    val t = rememberTranslate()
    val label = when {
        link.provider == Provider.Search -> t("place.booking.searchWeb")
        else -> {
            val site = link.name ?: t("place.booking.providers.${link.provider.key}")
            if (link.search) t("place.booking.searchOn", mapOf("site" to site)) else site
        }
    }
    val brand = when (link.provider) {
        is Provider.Venue, Provider.GoogleHotels -> BookingBrand.named(link.provider.key)
        Provider.Other -> BookingBrand.of(link.url)
        else -> null
    }
    // What the page shows: a booking site opens prefilled, anyone else's site just opens.
    val hint = when {
        link.search -> null
        link.provider == Provider.OwnSite || (link.provider == Provider.Other && brand == null) -> WebLink.siteName(link.url)
        kind == BookingKind.Table -> t("place.booking.seeTimes", mapOf("party" to labels.party(plan.party), "when" to labels.`when`(plan.day)))
        kind == BookingKind.Stay -> t("place.booking.seeRooms", mapOf("guests" to labels.party(plan.party), "nights" to labels.nights(plan.nights)))
        else -> null
    }
    val icon = when (link.provider) {
        Provider.OwnSite -> R.drawable.ic_language
        Provider.Search -> R.drawable.ic_search
        else -> null
    }
    BookingRow(
        title = label,
        onClick = { openUrl(link.url) },
        logo = { BookingLogo(brand, icon = icon, name = label) },
        detail = hint?.let { { Text(it, maxLines = 1) } },
    )
}
