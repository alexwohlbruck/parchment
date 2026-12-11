package app.parchment.lib.place.booking

import app.parchment.types.StayMoney
import app.parchment.types.StayOffer
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.sign

/** `lib/place/place-stay.ts`: the booking plan, its days and times, and hotel prices sorted for showing. */
object PlaceStay {
    /** Who is going and when. A stay lasts [nights]; a table ignores it. */
    data class Plan(val party: Int, /** Local day, YYYY-MM-DD. */ val day: String, val nights: Int)

    enum class DayLabel(val key: String) { Tonight("tonight"), Today("today"), Tomorrow("tomorrow") }

    data class OfferGroups(
        val featured: List<StayOffer>,
        val others: List<StayOffer>,
        /** Sellers left out of [others] until expanded. */
        val hidden: Int,
        /** The cheapest nightly price among the hidden sellers. */
        val hiddenFrom: StayMoney?,
    )

    data class GuestMarket(val currency: String, val nationality: String)

    val partySizes = (1..8).toList()
    val stayNights = listOf(1, 2, 3, 4, 5, 6, 7, 10, 14)
    private const val DAYS_AHEAD = 14
    private const val SHOWN_OTHERS = 3
    private val minute = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm")

    private val EURO_REGIONS = "AT BE HR CY EE FI FR DE GR IE IT LV LT LU MT NL PT SK SI ES".split(" ").toSet()
    private val REGION_CURRENCIES = mapOf(
        "US" to "USD", "GB" to "GBP", "CA" to "CAD", "AU" to "AUD", "NZ" to "NZD", "MX" to "MXN", "JP" to "JPY",
        "CH" to "CHF", "SE" to "SEK", "NO" to "NOK", "DK" to "DKK", "BR" to "BRL", "AR" to "ARS", "CO" to "COP", "CL" to "CLP",
    )

    fun addNights(day: String, nights: Int): String =
        runCatching { LocalDate.parse(day).plusDays(nights.toLong()).toString() }.getOrDefault(day)

    /** Two people, tonight, one night: the booking most people make. */
    fun defaultPlan(today: LocalDate = LocalDate.now()) = Plan(party = 2, day = today.toString(), nights = 1)

    fun upcomingDays(today: LocalDate = LocalDate.now()): List<String> = (0 until DAYS_AHEAD).map { today.plusDays(it.toLong()).toString() }

    /** The guest's currency and country, from the app locale's region. */
    fun guestMarket(locale: String): GuestMarket {
        val parts = locale.split('-', '_')
        val region = if (parts.size > 1) parts[1].uppercase() else "US"
        val currency = if (region in EURO_REGIONS) "EUR" else REGION_CURRENCIES[region] ?: "USD"
        val isCountry = region.length == 2 && region.all { it in 'A'..'Z' }
        return GuestMarket(currency, if (isCountry) region else "US")
    }

    /** Dinner time on the chosen day, or the next half hour when that has passed. */
    fun tableTime(day: String, now: LocalDateTime = LocalDateTime.now()): String {
        val date = runCatching { LocalDate.parse(day) }.getOrNull() ?: return "${day}T19:00"
        var at = date.atTime(19, 0)
        if (at < now) {
            val hour = now.truncatedTo(ChronoUnit.HOURS)
            at = hour.plusMinutes(if (now.minute < 30) 30 else 60)
        }
        return at.format(minute)
    }

    fun dayLabel(day: String, kind: BookingKind, today: LocalDate = LocalDate.now()): DayLabel? = when (day) {
        today.toString() -> if (kind == BookingKind.Stay || kind == BookingKind.Table) DayLabel.Tonight else DayLabel.Today
        today.plusDays(1).toString() -> DayLabel.Tomorrow
        else -> null
    }

    /** The plan as booking sites read it. */
    fun venuePlan(plan: Plan, now: LocalDateTime = LocalDateTime.now()) =
        VenuePlan(plan.party, plan.day, addNights(plan.day, plan.nights), tableTime(plan.day, now))

    /** A night's price with taxes and fees, so sellers compare like for like; the pre-tax rate only when that's all there is. */
    fun nightlyPrice(offer: StayOffer, nights: Int): StayMoney? {
        val total = offer.total ?: return offer.nightly
        val each = total.amount / maxOf(1, nights)
        return StayMoney(sign(each) * floor(abs(each) + 0.5), total.currency)
    }

    /** Featured sellers above everyone else cheapest first, optionally only those that cancel free, with the long tail folded away. */
    fun groupOffers(offers: List<StayOffer>, nights: Int, freeCancellationOnly: Boolean, expanded: Boolean): OfferGroups {
        val kept = if (freeCancellationOnly) offers.filter { it.freeCancellation } else offers
        val rest = kept.filterNot { it.featured }.sortedBy { nightlyPrice(it, nights)?.amount ?: Double.POSITIVE_INFINITY }
        val others = if (expanded) rest else rest.take(SHOWN_OTHERS)
        val folded = rest.drop(others.size)
        return OfferGroups(kept.filter { it.featured }, others, folded.size, folded.firstOrNull()?.let { nightlyPrice(it, nights) })
    }
}
