package app.parchment.components.friends

import android.Manifest
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.settings.SettingsIcon
import app.parchment.components.settings.SettingsRow
import app.parchment.components.settings.SettingsSection
import app.parchment.components.ui.t
import kotlinx.coroutines.launch

/**
 * "Let me know when friends check my location" (20h-d), in Settings → Behavior and Lookout's sharing footer. Turning it
 * on asks for notifications directly; declining keeps it on and says so.
 */
@Composable
fun NotifyOnLookSection(modifier: Modifier = Modifier, title: String? = null) {
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sharing = container.locationSharingStore
    val on by sharing.notifyOnLook.collectAsStateWithLifecycle()
    val off by sharing.notificationsOff.collectAsStateWithLifecycle()
    val route by container.devicesStore.pushRoute.collectAsStateWithLifecycle()
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { scope.launch { sharing.setNotifyOnLook(true) } }
    val toggle = { next: Boolean ->
        if (next) ask.launch(Manifest.permission.POST_NOTIFICATIONS) else scope.launch { sharing.setNotifyOnLook(false) }
        Unit
    }
    SettingsSection(
        listOf(
            SettingsRow(
                headline = t("friends.looks.setting"),
                supporting = t("friends.looks.settingDescription"),
                leading = { SettingsIcon(painterResource(R.drawable.ic_visibility)) },
                trailing = { Switch(checked = on, onCheckedChange = toggle) },
                onClick = { toggle(!on) },
                caption = if (on && (!route || off)) {
                    {
                        Column {
                            if (!route) Text(t("friends.looks.needsPush"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                            if (off) {
                                Text(t("friends.looks.notificationsOff"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                                TextButton(onClick = {
                                    context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
                                }) { Text(t("backgroundLocation.settings.open")) }
                            }
                        }
                    }
                } else null,
            ),
        ),
        modifier,
        title = title,
    )
}
