package app.parchment.types

import kotlinx.serialization.Serializable

// Mirror server/src/types/vehicle.types.ts (`UserVehicleDto`), narrowed as TripTypes does.

/** A car or bike the user owns, and where they left it. Dates are ISO strings. */
@Serializable
data class UserVehicle(
    val id: String,
    val type: String,
    val energyType: String? = null,
    val name: String? = null,
    val isActive: Boolean = false,
    val lastKnownLocation: Coordinates? = null,
    val locationSource: String? = null,
    val locationUpdatedAt: String? = null,
    val createdAt: String? = null,
    val updatedAt: String? = null,
)

@Serializable
data class UserVehicles(val vehicles: List<UserVehicle> = emptyList())

@Serializable
data class OneVehicle(val vehicle: UserVehicle)
