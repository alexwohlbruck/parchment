package app.parchment.views.notes

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.parchment.R
import app.parchment.components.placeholder.SheetPlaceholder
import app.parchment.lib.i18n.t
import app.parchment.router.Route

@Composable
fun NoteDetail(route: Route.Note) = SheetPlaceholder(t(R.string.notes__noteTitle, mapOf("id" to route.id)), route)
