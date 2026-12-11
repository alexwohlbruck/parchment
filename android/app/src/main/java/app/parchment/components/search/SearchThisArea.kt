package app.parchment.components.search

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ElevatedButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.router.LocalAppNavigator
import app.parchment.router.LocalMapCanvasState
import app.parchment.router.Route

/** The prompt to re-run the results in the current view, while the open results view offers one. */
@Composable
fun SearchThisArea(modifier: Modifier = Modifier) {
    val store = LocalAppContainer.current.searchStore
    val canvas = LocalMapCanvasState.current
    val navigator = LocalAppNavigator.current
    val state by store.state.collectAsStateWithLifecycle()
    val slide = with(LocalDensity.current) { 8.dp.roundToPx() }
    val shown = state.pendingAreaSearch && !state.loading && navigator.current is Route.SearchResults && navigator.current == state.route
    AnimatedVisibility(
        shown,
        modifier = modifier,
        enter = fadeIn(tween(200)) + slideInVertically(tween(200)) { -slide },
        exit = fadeOut(tween(150)) + slideOutVertically(tween(150)) { -slide },
    ) {
        ElevatedButton(onClick = { store.rerun(canvas) }, contentPadding = ButtonDefaults.ButtonWithIconContentPadding) {
            Icon(painterResource(R.drawable.ic_search), contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
            Text(stringResource(R.string.map__searchThisArea))
        }
    }
}
