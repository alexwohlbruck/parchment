package app.parchment.views.library.routes

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.parchment.R
import app.parchment.components.placeholder.SheetPlaceholder
import app.parchment.router.Route

@Composable
fun RouteBuilder(route: Route) = SheetPlaceholder(stringResource(if (route is Route.RouteBuilderEdit) R.string.general__edit else R.string.library__actions__newRoute), route)
