package app.parchment.components.guidance

import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.PictureInPictureModeChangedInfo
import androidx.core.util.Consumer
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.components.directions.ManeuverIcon
import app.parchment.components.transit.bullets.BulletSize
import app.parchment.components.transit.bullets.RouteBullet
import app.parchment.services.guidance.GuidanceNotification

/** Guidance in picture-in-picture: the notification's maneuver or line, distance and road, sized for the small window. */
@Composable
fun GuidancePip() {
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val units by container.appStore.unitSystem.collectAsStateWithLifecycle()
    val state by container.guidanceStore.state.collectAsStateWithLifecycle()
    val preferences by container.navigationPreferencesStore.guidance.collectAsStateWithLifecycle()
    val notifications = remember(units) { GuidanceNotification(context, container.strings, units) }
    val preview by container.pipPreview.collectAsStateWithLifecycle()
    val content = preview ?: remember(state, preferences, notifications) { notifications.content(state, container.guidanceStore.isMuted) }
    val (background, onBackground) = guidanceBannerColors()
    Surface(Modifier.fillMaxSize(), color = background, contentColor = onBackground) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val line = content.line
            when {
                line != null -> RouteBullet(line.name, line.color, line.textColor, size = BulletSize.Lg)
                content.maneuver != null -> ManeuverIcon(content.maneuver, Modifier.size(44.dp))
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                content.shortText?.takeIf { it != content.title }?.let {
                    Text(it, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
                Text(content.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Whether the activity is showing as picture-in-picture. */
@Composable
fun rememberInPictureInPicture(): Boolean {
    val activity = LocalActivity.current as? ComponentActivity ?: return false
    var inPip by remember { mutableStateOf(activity.isInPictureInPictureMode) }
    DisposableEffect(activity) {
        val listener = Consumer<PictureInPictureModeChangedInfo> { inPip = it.isInPictureInPictureMode }
        activity.addOnPictureInPictureModeChangedListener(listener)
        onDispose { activity.removeOnPictureInPictureModeChangedListener(listener) }
    }
    return inPip
}
