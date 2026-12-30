package app.parchment.components.map.markers

import android.graphics.Color
import app.parchment.lib.guidance.PuckState
import app.parchment.lib.guidance.VehicleChoice
import app.parchment.lib.guidance.VehicleIndicator
import app.parchment.types.Coordinates
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.VehiclePuck

private val VEHICLE_MODELS = mapOf(
    VehicleIndicator.Hatchback to VehiclePuck.MODEL_HATCHBACK,
    VehicleIndicator.Suv to VehiclePuck.MODEL_SUV,
    VehicleIndicator.Pickup to VehiclePuck.MODEL_PICKUP,
    VehicleIndicator.Bike to VehiclePuck.MODEL_BIKE,
)

/**
 * The traveller on one map, turned to its facing: the chosen 3D vehicle where one applies (`useGuidanceVehicle`), else
 * the navigation disc drawn by [disc], which shows a dot while the facing is unknown.
 */
class GuidancePuck(val map: MapLibreMap, private val disc: (NavigationPose?) -> Unit) {
    private var vehicle: VehiclePuck? = null

    fun draw(choice: VehicleChoice, puck: PuckState, at: Coordinates, facing: Double?, lift: Double) {
        val model = VEHICLE_MODELS[choice.indicator]
        val color = Color.parseColor(choice.color)
        if (model == null) clearVehicle() else showVehicle(model, color, at, facing ?: puck.bearing, lift)
        disc(if (model == null) NavigationPose(at, facing, color, choice.color, puck.estimated, lift) else null)
    }

    fun clearVehicle() {
        if (vehicle != null) map.setVehiclePuck(null)
        vehicle = null
    }

    private fun showVehicle(model: Int, color: Int, at: Coordinates, bearing: Double, lift: Double) {
        val shown = vehicle?.let { if (it.model != model || it.color != color) it.withModel(model, color) else it }
            ?: VehiclePuck(model, color, at.lat, at.lng, bearing)
        vehicle = shown
        map.setVehiclePuck(shown.withPose(at.lat, at.lng, bearing).withLift(lift))
    }
}
