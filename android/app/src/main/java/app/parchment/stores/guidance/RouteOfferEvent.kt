package app.parchment.stores.guidance

import app.parchment.lib.guidance.OfferReason

/** A way to finish the segment that guidance is offering, with what taking or waving it off does wherever it's answered. */
class RouteOfferEvent(
    val reason: OfferReason,
    val saved: Double,
    val via: String?,
    val accept: () -> Unit,
    val dismiss: () -> Unit,
)
