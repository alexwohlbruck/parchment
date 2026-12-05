package app.parchment.views.offline

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.parchment.R
import app.parchment.components.placeholder.SheetPlaceholder
import app.parchment.router.Route

@Composable
fun OfflineMaps(route: Route) = SheetPlaceholder(stringResource(R.string.offline_maps_title), route)
