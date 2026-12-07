package app.parchment.views.lookout

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.parchment.R
import app.parchment.components.placeholder.SheetPlaceholder
import app.parchment.router.Route

@Composable
fun Lookout(route: Route) = SheetPlaceholder(stringResource(R.string.palette__commands__goto__pages__lookout), route)
