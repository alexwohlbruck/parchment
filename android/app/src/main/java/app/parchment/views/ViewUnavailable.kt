package app.parchment.views

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.parchment.R
import app.parchment.components.placeholder.SheetPlaceholder
import app.parchment.router.Route

@Composable
fun ViewUnavailable(route: Route) = SheetPlaceholder(stringResource(R.string.offline__viewUnavailable__title), route)
