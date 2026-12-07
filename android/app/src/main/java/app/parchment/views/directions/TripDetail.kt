package app.parchment.views.directions

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.parchment.R
import app.parchment.components.placeholder.SheetPlaceholder
import app.parchment.lib.text.capitalize
import app.parchment.router.Route

/** The trip page is 14b's; until then a placeholder, while the trip stays drawn on the map. */
@Composable
fun TripDetail(route: Route.Trip) = SheetPlaceholder(capitalize(stringResource(R.string.library__entities__trips__title__singular)), route)
