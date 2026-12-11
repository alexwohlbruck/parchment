package app.parchment.views.library.layers

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.parchment.R
import app.parchment.components.placeholder.SheetPlaceholder
import app.parchment.router.Route

@Composable
fun LayerEditor(route: Route) = SheetPlaceholder(stringResource(if (route is Route.LayerEditor) R.string.layers__editor__editTitle else R.string.layers__editor__newTitle), route)
