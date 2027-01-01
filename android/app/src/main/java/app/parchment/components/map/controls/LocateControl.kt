package app.parchment.components.map.controls

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import app.parchment.R
import app.parchment.components.ui.HoverTooltip
import app.parchment.components.map.MapCanvasState
import kotlinx.coroutines.flow.first

private val LOCATION_PERMISSIONS = arrayOf(
    Manifest.permission.ACCESS_FINE_LOCATION,
    Manifest.permission.ACCESS_COARSE_LOCATION,
)

/** Follows the user, asking for location permission first when the app doesn't have it. */
@Composable
fun rememberLocate(state: MapCanvasState): () -> Unit {
    val context = LocalContext.current
    val requestPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { granted ->
        if (granted.values.any { it }) state.followUserLocation(context)
    }
    return {
        val granted = LOCATION_PERMISSIONS.any {
            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        }
        if (granted) state.followUserLocation(context) else requestPermission.launch(LOCATION_PERMISSIONS)
    }
}

@Composable
fun LocateControl(state: MapCanvasState, modifier: Modifier = Modifier) {
    val locate = rememberLocate(state)
    val label = stringResource(R.string.map__controls__locate)
    HoverTooltip(label) {
        MapControlButton(
            onClick = locate,
            modifier = modifier,
            size = MapControlMetrics.prominentSize,
            corner = if (state.isFollowingUser) MapControlMetrics.prominentSize / 2 else MapControlMetrics.prominentCorner,
            selected = state.isFollowingUser,
        ) {
            Icon(painterResource(if (state.isFollowingUser) R.drawable.ic_my_location else R.drawable.ic_location_searching), contentDescription = label)
        }
    }
}

/** Startup location "My current location": locates once the first style loads, exactly as tapping Locate would. */
@Composable
fun StartupLocate(state: MapCanvasState, enabled: () -> Boolean) {
    val locate = rememberLocate(state)
    LaunchedEffect(Unit) {
        snapshotFlow { state.isStyleLoaded }.first { it }
        if (enabled()) locate()
    }
}
