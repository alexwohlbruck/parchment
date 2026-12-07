package app.parchment.views.ask

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.parchment.R
import app.parchment.components.placeholder.SheetPlaceholder
import app.parchment.router.Route

@Composable
fun Ask(route: Route) = SheetPlaceholder(stringResource(R.string.ask__title), route)
