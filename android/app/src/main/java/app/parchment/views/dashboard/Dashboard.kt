package app.parchment.views.dashboard

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.parchment.R
import app.parchment.components.placeholder.SheetPlaceholder
import app.parchment.router.Route

@Composable
fun Dashboard(route: Route) = SheetPlaceholder(stringResource(R.string.dashboard__title), route)
