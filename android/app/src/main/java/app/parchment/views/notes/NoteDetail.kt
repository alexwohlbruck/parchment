package app.parchment.views.notes

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.parchment.R
import app.parchment.components.placeholder.SheetPlaceholder
import app.parchment.router.Route

@Composable
fun NoteDetail(route: Route.Note) = SheetPlaceholder(stringResource(R.string.note_title, route.id), route)
