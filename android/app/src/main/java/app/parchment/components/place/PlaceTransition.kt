package app.parchment.components.place

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import app.parchment.components.ui.sharedPageContainer
import app.parchment.components.ui.sharedPageElement
import app.parchment.router.PlaceRoute

// The container transform (00c) from a row that opens a place into the place sheet, keyed by the place it opens.

private enum class PlacePart { Container, Title, Icon }

private data class PlaceTransitionKey(val place: PlaceRoute, val part: PlacePart)

/** The place the surrounding place view shows, so its header can meet the row it was opened from. */
val LocalPlaceTransition = compositionLocalOf<PlaceRoute?> { null }

@Composable
private fun Modifier.placePart(route: PlaceRoute?, part: PlacePart): Modifier {
    route ?: return this
    val key = PlaceTransitionKey(route.placeKey, part)
    return if (part == PlacePart.Container) sharedPageContainer(key) else sharedPageElement(key)
}

/** A row, or the place view, that grows into the other when [route] opens or closes. */
@Composable
fun Modifier.placeContainer(route: PlaceRoute?) = placePart(route, PlacePart.Container)

@Composable
fun Modifier.placeTitle(route: PlaceRoute?) = placePart(route, PlacePart.Title)

@Composable
fun Modifier.placeIcon(route: PlaceRoute?) = placePart(route, PlacePart.Icon)
