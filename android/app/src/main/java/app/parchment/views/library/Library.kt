package app.parchment.views.library

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.parchment.R
import app.parchment.components.sheet.SheetHeader
import app.parchment.router.LibraryKind
import app.parchment.router.LocalAppNavigator
import app.parchment.router.Route
import app.parchment.views.library.canvas.Canvases
import app.parchment.views.library.collections.Collections
import app.parchment.views.library.layers.Layers
import app.parchment.views.library.routes.Routes
import app.parchment.views.library.trips.Trips

/** The library's tabs, each a route of its own as on the web. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Library(route: Route.Library) {
    val navigator = LocalAppNavigator.current
    Column {
        SheetHeader(stringResource(R.string.library_title))
        PrimaryScrollableTabRow(
            selectedTabIndex = route.tab.ordinal,
            edgePadding = 16.dp,
            containerColor = Color.Transparent,
        ) {
            LibraryKind.entries.forEach { kind ->
                Tab(
                    selected = kind == route.tab,
                    onClick = { navigator.replace(Route.Library(kind)) },
                    text = { Text(stringResource(kind.title)) },
                )
            }
        }
        when (route.tab) {
            LibraryKind.Collections -> Collections(route)
            LibraryKind.Routes -> Routes(route)
            LibraryKind.Layers -> Layers(route)
            LibraryKind.Canvases -> Canvases(route)
            LibraryKind.Trips -> Trips(route)
        }
    }
}

private val LibraryKind.title
    get() = when (this) {
        LibraryKind.Collections -> R.string.library_collections
        LibraryKind.Routes -> R.string.library_routes
        LibraryKind.Layers -> R.string.library_layers
        LibraryKind.Canvases -> R.string.library_canvases
        LibraryKind.Trips -> R.string.library_trips
    }
