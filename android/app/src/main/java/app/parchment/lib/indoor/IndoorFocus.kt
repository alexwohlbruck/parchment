package app.parchment.lib.indoor

/** A floor of a venue and what its signs call it. */
data class IndoorLevel(val level: Double, val name: String)

/** The venue in view, its floors top first, and the one that shows; null is its outside. */
data class IndoorFocus(val venue: Long, val name: String?, val levels: List<IndoorLevel>, val level: Double?)
