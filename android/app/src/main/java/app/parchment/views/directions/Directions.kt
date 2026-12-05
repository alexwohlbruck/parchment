package app.parchment.views.directions

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.parchment.R
import app.parchment.components.placeholder.SheetPlaceholder
import app.parchment.router.Route

@Composable
fun Directions(route: Route) = SheetPlaceholder(stringResource(R.string.directions_title), route)
