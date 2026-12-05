package app.parchment.views.library.canvas

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.parchment.R
import app.parchment.components.placeholder.SheetPlaceholder
import app.parchment.router.Route

@Composable
fun CanvasEditor(route: Route) = SheetPlaceholder(stringResource(R.string.canvas_title), route)
