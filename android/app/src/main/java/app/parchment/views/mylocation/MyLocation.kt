package app.parchment.views.mylocation

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.parchment.R
import app.parchment.components.placeholder.SheetPlaceholder
import app.parchment.router.Route

@Composable
fun MyLocation(route: Route) = SheetPlaceholder(stringResource(R.string.myLocation__title), route)
