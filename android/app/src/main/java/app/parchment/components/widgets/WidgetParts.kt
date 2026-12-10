package app.parchment.components.widgets

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import app.parchment.MainActivity
import app.parchment.ParchmentApp
import app.parchment.lib.platform.PlatformSnapshot
import app.parchment.services.system.AppStrings
import app.parchment.services.widgets.WidgetRefreshWorker
import kotlinx.coroutines.launch

internal val WIDGET_CORNER = 24.dp

internal val Context.container get() = (applicationContext as ParchmentApp).container
internal val Context.strings: AppStrings get() = container.strings

/** Keeps the shared refresh job in step with the widgets on the home screen, and fetches for a new one. */
internal fun startRefreshing(context: Context) {
    context.container.scope.launch {
        if (WidgetRefreshWorker.schedule(context)) WidgetRefreshWorker.refreshNow(context)
    }
}

/** Opens the app as the launcher does. */
internal fun openApp(context: Context): Action =
    actionStartActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

/** The one-line state a widget shows in place of its content: signed out, or nothing saved to show. */
internal fun emptyMessage(snapshot: PlatformSnapshot, hasPlace: Boolean, strings: AppStrings): String? = when {
    !snapshot.signedIn -> strings.t("platform.widget.signIn")
    !hasPlace -> strings.t("platform.widget.noPlaces")
    else -> null
}

/** A widget-wide message that opens the app. */
@Composable
internal fun WidgetMessage(text: String, open: Action) {
    Box(
        GlanceModifier.fillMaxSize().background(GlanceTheme.colors.widgetBackground).cornerRadius(WIDGET_CORNER).padding(12.dp).clickable(open),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 14.sp, textAlign = TextAlign.Center),
            maxLines = 3,
        )
    }
}
