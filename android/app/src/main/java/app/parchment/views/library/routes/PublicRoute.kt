package app.parchment.views.library.routes

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.parchment.R
import app.parchment.components.placeholder.SheetPlaceholder
import app.parchment.lib.text.capitalize
import app.parchment.router.Route

@Composable
fun PublicRoute(route: Route) = SheetPlaceholder(capitalize(stringResource(R.string.library__entities__routes__title__singular)), route)
