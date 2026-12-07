package app.parchment.views.friends

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.parchment.R
import app.parchment.components.placeholder.SheetPlaceholder
import app.parchment.router.Route

@Composable
fun FriendDetail(route: Route) = SheetPlaceholder(stringResource(R.string.friends__title), route)
