package app.parchment.views.guidance

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.parchment.R
import app.parchment.components.placeholder.ImmersivePlaceholder
import app.parchment.router.Route

@Composable
fun RoutePreview(route: Route) = ImmersivePlaceholder(stringResource(R.string.guidance__preview__title), route)
