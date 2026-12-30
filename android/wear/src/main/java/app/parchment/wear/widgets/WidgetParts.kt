@file:SuppressLint("RestrictedApi")

package app.parchment.wear.widgets

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.compose.remote.creation.compose.action.rememberPendingIntentAction
import androidx.compose.remote.creation.compose.layout.RemoteComposable
import androidx.compose.runtime.Composable
import androidx.glance.wear.core.ContainerInfo
import androidx.glance.wear.core.WearWidgetParams
import app.parchment.wear.MainActivity

/** Opens the watch app at [open] (a `MainActivity.OPEN_*` destination), as the tiles' buttons do. */
@RemoteComposable
@Composable
fun openAppAction(open: String) = rememberPendingIntentAction { context -> openAppIntent(context, open) }

fun openAppIntent(context: Context, open: String): PendingIntent = PendingIntent.getActivity(
    context,
    open.hashCode(),
    Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN, open).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
)

val WearWidgetParams.isSmall get() = containerType == ContainerInfo.CONTAINER_TYPE_SMALL
