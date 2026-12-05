package app.parchment.views.search

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.parchment.R
import app.parchment.components.placeholder.SheetPlaceholder
import app.parchment.router.Route

@Composable
fun Search(route: Route) = SheetPlaceholder(stringResource(R.string.search_title), route)
