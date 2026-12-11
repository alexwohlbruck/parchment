package app.parchment.components.place.booking

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import app.parchment.R
import androidx.compose.ui.graphics.luminance
import app.parchment.lib.color.PaletteHue
import app.parchment.lib.color.shade
import app.parchment.lib.AppInfo
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.place.booking.PlaceStay
import app.parchment.types.StayMoney
import app.parchment.types.StayOffer
import app.parchment.types.StayOffers
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale

/** `StayPrices.vue`: every seller's nightly price for the plan, featured sellers first. */
@Composable
fun StayPrices(offers: StayOffers?, loading: Boolean, nights: Int, openUrl: (String) -> Unit) {
    val t = rememberTranslate()
    var freeCancellationOnly by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }
    LaunchedEffect(offers) { expanded = false }
    val groups = PlaceStay.groupOffers(offers?.offers.orEmpty(), nights, freeCancellationOnly, expanded)

    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(freeCancellationOnly, role = Role.Switch) { freeCancellationOnly = it }
            .padding(start = CAPTION_INSET, end = ROW_SIDE),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(t("place.booking.offers.freeCancellationOnly"), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(freeCancellationOnly, onCheckedChange = null)
    }
    when {
        loading -> repeat(3) { BookingRowSkeleton(priced = true) }
        groups.featured.isEmpty() && groups.others.isEmpty() -> Caption(t("place.booking.offers.noneFree"))
        else -> {
            groups.featured.forEach { OfferRow(it, nights, openUrl) }
            groups.others.forEachIndexed { index, offer ->
                if (index == 0 && groups.featured.isNotEmpty()) Caption(t("place.booking.offers.allOptions"))
                OfferRow(offer, nights, openUrl)
            }
            if (groups.hidden > 0) {
                Box(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { expanded = true }.padding(start = CAPTION_INSET, end = ROW_SIDE),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(
                        groups.hiddenFrom?.let { t("place.booking.offers.morePricesFrom", mapOf("price" to money(it))) }
                            ?: t.plural("place.booking.offers.morePrices", groups.hidden),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}

@Composable
private fun OfferRow(offer: StayOffer, nights: Int, openUrl: (String) -> Unit) {
    val t = rememberTranslate()
    val markers = listOfNotNull(
        t("place.booking.offers.inApp").takeIf { offer.bookHere }?.let { it to MaterialTheme.colorScheme.primary },
        t("place.booking.offers.official").takeIf { offer.official }?.let { it to null },
        t("place.booking.offers.freeCancellation").takeIf { offer.freeCancellation }?.let { it to freeCancellationColor },
    )
    BookingRow(
        title = if (offer.bookHere) AppInfo.NAME_SHORT else offer.seller,
        onClick = { openUrl(offer.url) },
        logo = {
            BookingLogo(
                imageUrl = offer.logo.takeUnless { offer.bookHere },
                icon = R.drawable.ic_bed.takeIf { offer.bookHere },
                name = offer.seller,
                tinted = offer.bookHere,
            )
        },
        detail = markers.takeIf { it.isNotEmpty() }?.let {
            {
                Text(
                    buildAnnotatedString {
                        markers.forEachIndexed { i, (text, color) ->
                            if (i > 0) append(" · ")
                            if (color != null) withStyle(SpanStyle(color = color)) { append(text) } else append(text)
                        }
                    },
                    maxLines = 1,
                )
            }
        },
        trailing = {
            Text(
                PlaceStay.nightlyPrice(offer, nights)?.let(::money) ?: t("place.booking.offers.seePrice"),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
        },
    )
}

/** Forest green, as the open-now status, lifted on dark surfaces. */
private val freeCancellationColor: Color
    @Composable get() = Color(PaletteHue.Forest.shade(if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) 400 else 600))

internal fun money(money: StayMoney, locale: Locale = Locale.getDefault()): String = NumberFormat.getCurrencyInstance(locale).apply {
    runCatching { currency = Currency.getInstance(money.currency) }
    maximumFractionDigits = 0
    minimumFractionDigits = 0
}.format(money.amount)
