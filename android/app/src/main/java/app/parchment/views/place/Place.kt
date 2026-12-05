package app.parchment.views.place

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.parchment.R
import app.parchment.components.placeholder.SheetPlaceholder
import app.parchment.router.Route

/** Every place route: by OSM element, provider id, named location or bare coordinates. */
@Composable
fun Place(route: Route) =
    SheetPlaceholder((route as? Route.PlaceLocation)?.placeName ?: stringResource(R.string.place_title), route)
