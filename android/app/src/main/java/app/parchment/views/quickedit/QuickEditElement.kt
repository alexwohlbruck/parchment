package app.parchment.views.quickedit

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.parchment.R
import app.parchment.components.placeholder.SheetPlaceholder
import app.parchment.router.Route

@Composable
fun QuickEditElement(route: Route) = SheetPlaceholder(stringResource(R.string.quick_edit_element_title), route)
