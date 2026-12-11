package app.parchment.components.transit.bullets

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import app.parchment.lib.transit.boardRunTripId
import app.parchment.router.LocalAppNavigator
import app.parchment.router.Route
import app.parchment.router.TransitRouteQuery
import app.parchment.types.TransitDeparture

/** Opens a line's page, following [OpenTransitLine.invoke]'s run when given one. Without a feed it does nothing. */
fun interface OpenTransitLine {
    operator fun invoke(feedId: String?, routeId: String, trip: String?)

    /** Opens [departure]'s line, following that run. */
    fun departure(feedId: String?, departure: TransitDeparture) =
        invoke(feedId, departure.route.id, feedId?.let { feed -> departure.trip.id.ifEmpty { null }?.let { boardRunTripId(it, feed) } })
}

@Composable
fun rememberOpenTransitLine(): OpenTransitLine {
    val navigator = LocalAppNavigator.current
    return remember(navigator) {
        OpenTransitLine { feedId, routeId, trip ->
            if (!feedId.isNullOrEmpty() && routeId.isNotEmpty()) navigator.navigate(Route.TransitRoute(feedId, routeId, TransitRouteQuery(trip = trip)))
        }
    }
}

/** Desaturates what it draws, for a line that isn't running. */
private val dimmedPaint = Paint().apply {
    alpha = 0.4f
    colorFilter = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0.5f) })
}

/** Draws a bullet faded and desaturated when [dim], as a line that isn't running. */
fun Modifier.dimmedBullet(dim: Boolean): Modifier = if (!dim) this else drawWithContent {
    drawIntoCanvas { canvas ->
        canvas.saveLayer(Rect(Offset.Zero, size), dimmedPaint)
        drawContent()
        canvas.restore()
    }
}
