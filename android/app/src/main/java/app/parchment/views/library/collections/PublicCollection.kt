package app.parchment.views.library.collections

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.parchment.R
import app.parchment.components.placeholder.SheetPlaceholder
import app.parchment.router.Route

@Composable
fun PublicCollection(route: Route) = SheetPlaceholder(stringResource(R.string.collection_title), route)
