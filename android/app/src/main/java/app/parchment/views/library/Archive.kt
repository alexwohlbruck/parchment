package app.parchment.views.library

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.parchment.R
import app.parchment.components.placeholder.SheetPlaceholder
import app.parchment.router.LibraryKind
import app.parchment.router.Route

@Composable
fun Archive(route: Route.LibraryArchive) = SheetPlaceholder(
    stringResource(
        when (route.kind) {
            LibraryKind.Collections -> R.string.library_archive_collections
            LibraryKind.Routes -> R.string.library_archive_routes
            LibraryKind.Layers -> R.string.library_archive_layers
            LibraryKind.Canvases -> R.string.library_archive_canvases
            LibraryKind.Trips -> R.string.library_archive_trips
        },
    ),
    route,
)
