package app.parchment.views.transit

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.parchment.R
import app.parchment.components.placeholder.SheetPlaceholder
import app.parchment.router.Route

@Composable
fun TransitRouteDetail(route: Route) = SheetPlaceholder(stringResource(R.string.directions__modes__transit), route)
