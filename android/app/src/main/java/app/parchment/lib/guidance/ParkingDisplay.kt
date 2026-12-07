package app.parchment.lib.guidance

import app.parchment.lib.i18n.Translate
import kotlin.math.roundToInt

// The web's components/guidance/parking-display.ts and `ParkingPanel.vue`'s row text.

fun parkingOfferTitle(destination: ParkingDestination, t: Translate): String {
    val vehicle = destination.vehicle.id
    return destination.label?.let { t("guidance.parking.$vehicle.near", mapOf("place" to it)) } ?: t("guidance.parking.$vehicle.nearby")
}

fun parkingKindLabel(kind: ParkingKind, t: Translate): String = t("guidance.parking.kinds.${kind.id}")

/** The spot's name, else what kind of spot it is. */
fun parkingTitle(option: ParkingOption, t: Translate): String = option.name ?: parkingKindLabel(option.kind, t)

/** The street, the kind when the name took the title, and the fee, as far as each is known. */
fun parkingDetail(option: ParkingOption, t: Translate): String? = listOfNotNull(
    option.address?.takeIf { it != option.name },
    option.name?.let { parkingKindLabel(option.kind, t) },
    option.paid?.let { t(if (it) "guidance.parking.paid" else "guidance.parking.free") },
).joinToString(" · ").ifEmpty { null }

/** Whole minutes on foot, never under 1. */
fun parkingWalkMinutes(option: ParkingOption): Int = (option.walkSeconds / 60).roundToInt().coerceAtLeast(1)

fun isBikeParking(kind: ParkingKind): Boolean = kind == ParkingKind.Rack || kind == ParkingKind.Lockers || kind == ParkingKind.Shelter
