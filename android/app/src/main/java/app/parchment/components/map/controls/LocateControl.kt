package app.parchment.components.map.controls

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import app.parchment.R
import app.parchment.components.map.MapCanvasState

private val LOCATION_PERMISSIONS = arrayOf(
    Manifest.permission.ACCESS_FINE_LOCATION,
    Manifest.permission.ACCESS_COARSE_LOCATION,
)

@Composable
fun LocateControl(state: MapCanvasState, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val requestPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { granted ->
        if (granted.values.any { it }) state.followUserLocation(context)
    }

    MapControlButton(
        modifier = modifier,
        onClick = {
            val granted = LOCATION_PERMISSIONS.any {
                ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
            }
            if (granted) state.followUserLocation(context) else requestPermission.launch(LOCATION_PERMISSIONS)
        },
    ) {
        Icon(
            painterResource(if (state.isFollowingUser) R.drawable.ic_my_location else R.drawable.ic_location_searching),
            contentDescription = stringResource(R.string.map_locate),
        )
    }
}
