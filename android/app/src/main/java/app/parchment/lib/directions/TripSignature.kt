package app.parchment.lib.directions

// The web's lib/directions/trip-signature.ts: what makes a trip "the same way to go", across re-plans and devices.

data class SignatureSegment(
    val mode: String,
    val lineName: String? = null,
    val ownership: String? = null,
    val sharedVehicleType: String? = null,
    val shared: Boolean = sharedVehicleType != null,
)

fun tripSignature(segments: List<SignatureSegment>?): String {
    if (segments.isNullOrEmpty()) return ""
    val tokens = segments.mapNotNull { seg ->
        when {
            seg.mode == "transit" -> (seg.lineName?.ifEmpty { null } ?: "transit").lowercase()
            seg.ownership == "shared" || seg.shared -> "share-${seg.sharedVehicleType ?: "bike"}"
            seg.mode == "driving" -> "drive"
            seg.mode == "cycling" || seg.mode == "biking" -> "bike"
            // Walking legs are connective tissue: every trip has them.
            else -> null
        }
    }
    return if (tokens.isEmpty()) "walk" else tokens.joinToString(">")
}
