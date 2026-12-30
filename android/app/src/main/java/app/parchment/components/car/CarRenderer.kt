package app.parchment.components.car

import android.view.View
import app.parchment.lib.guidance.NavRoute
import app.parchment.lib.guidance.PuckState
import app.parchment.lib.guidance.VehicleChoice
import app.parchment.lib.imagery.ImagerySource
import app.parchment.lib.location.Road
import app.parchment.lib.map.Map3d
import app.parchment.lib.map.MapCamera
import app.parchment.lib.mapstyle.LabelSettings
import app.parchment.lib.mapstyle.MapStyleVariant
import app.parchment.lib.place.TappedPoi
import app.parchment.types.Coordinates

/** The car host owns framing, driving state and controls on both main and cluster displays. */
internal interface CarRenderer : AutoCloseable {
    val view: View
    val zoom: Double?
    fun saved(places: List<app.parchment.lib.layers.SavedPlace>, dark: Boolean)
    fun pace(fps: Int)
    fun show(visible: Boolean)
    fun style(variant: MapStyleVariant, imagery: List<ImagerySource>, layers: Map3d, labels: LabelSettings)
    fun camera(camera: MapCamera, padding: IntArray)
    fun fit(points: List<Coordinates>, padding: IntArray)
    fun pan(dx: Double, dy: Double)
    fun zoomBy(levels: Double)
    suspend fun roads(at: Coordinates): List<Road>
    fun poi(x: Float, y: Float): Pair<TappedPoi, Coordinates>?
    fun preview(routes: List<List<Coordinates>>, selected: Int)
    fun guide(route: NavRoute?)
    fun progress(metres: Double)
    fun draw(choice: VehicleChoice, puck: PuckState, position: Coordinates, heading: Double?)
    fun locate(at: Coordinates?)
}
