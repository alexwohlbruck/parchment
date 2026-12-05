package app.parchment.views.library.routes

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.parchment.components.placeholder.debugParams
import app.parchment.components.ui.ComingSoon
import app.parchment.router.Route

/** The routes tab of the library. */
@Composable
fun Routes(route: Route) = ComingSoon(debugParams(route), Modifier.padding(16.dp))
