package app.parchment.views.library.routes

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.parchment.R
import app.parchment.components.placeholder.SheetPlaceholder
import app.parchment.router.Route

@Composable
fun RouteDetail(route: Route) = SheetPlaceholder(stringResource(R.string.route_title), route)
