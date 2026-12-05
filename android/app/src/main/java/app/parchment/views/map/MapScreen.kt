package app.parchment.views.map

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.parchment.components.map.MapCanvasState
import app.parchment.components.map.controls.CompassControl
import app.parchment.components.map.controls.LocateControl
import app.parchment.components.sheet.BottomSheetState
import app.parchment.components.sheet.SheetDetent
import app.parchment.components.sheet.rememberBottomSheetState
import app.parchment.components.shell.nav.MobileNavigation
import app.parchment.router.AppRoute
import kotlin.math.roundToInt

private val CONTROL_MARGIN = 16.dp
private val CHROME_FADE_DISTANCE = 48.dp

/** The map route: floating controls and the home sheet over the always-mounted map canvas. */
@Composable
fun MapScreen(
    mapCanvasState: MapCanvasState,
    initialSheet: SheetDetent,
    onNavigate: (AppRoute) -> Unit,
    accountMenuOpen: Boolean = false,
) {
    val sheetState = rememberBottomSheetState(initialSheet)
    val fadeDistance = with(LocalDensity.current) { CHROME_FADE_DISTANCE.toPx() }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val containerHeight = constraints.maxHeight
        SideEffect { mapCanvasState.bottomInset = (containerHeight - sheetState.offsets.peek).roundToInt() }
        val chrome = Modifier.graphicsLayer { alpha = chromeAlpha(sheetState, fadeDistance) }
        val chromeVisible by remember { derivedStateOf { chromeAlpha(sheetState, fadeDistance) > 0f } }

        if (chromeVisible) CompassControl(
            mapCanvasState,
            chrome
                .align(Alignment.TopEnd)
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(top = 8.dp, end = CONTROL_MARGIN),
        )
        if (chromeVisible) LocateControl(
            mapCanvasState,
            chrome
                .align(Alignment.BottomEnd)
                .offset { IntOffset(0, (sheetState.top - containerHeight).roundToInt()) }
                .padding(end = CONTROL_MARGIN, bottom = CONTROL_MARGIN),
        )

        StatusBarScrim()
        MobileNavigation(sheetState, onNavigate, Modifier.fillMaxSize(), accountMenuOpen)
    }
}

/** Keeps the status bar legible over any map, like the web's `safe-area-blur`. */
@Composable
private fun StatusBarScrim() {
    val surface = MaterialTheme.colorScheme.surface
    val height = with(LocalDensity.current) { (WindowInsets.statusBars.getTop(this) * 1.5f).toDp() }
    Box(
        Modifier
            .fillMaxWidth()
            .height(height)
            .background(Brush.verticalGradient(listOf(surface.copy(alpha = 0.7f), Color.Transparent))),
    )
}

/** Shown while the sheet rests at its peek, gone once it rises past [fadeDistance]. */
private fun chromeAlpha(sheet: BottomSheetState, fadeDistance: Float): Float =
    (1f - (sheet.offsets.peek - sheet.top) / fadeDistance).coerceIn(0f, 1f)
