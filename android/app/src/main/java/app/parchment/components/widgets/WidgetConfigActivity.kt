package app.parchment.components.widgets

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.glance.appwidget.updateAll
import app.parchment.R
import app.parchment.components.shell.AppThemed
import app.parchment.components.ui.CompactListRow
import app.parchment.components.ui.EmptyState
import app.parchment.lib.platform.SnapshotPlace
import app.parchment.services.widgets.WidgetRefreshWorker
import kotlinx.coroutines.launch

/**
 * Choosing what a departures or trip time widget shows (23d): saved places for departures, frequents for trip time,
 * with the one it already shows selected. Optional: an unconfigured widget shows its default.
 */
class WidgetConfigActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val widgetId = intent?.extras?.getInt(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID) ?: AppWidgetManager.INVALID_APPWIDGET_ID
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return finish()
        setResult(RESULT_CANCELED, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
        val provider = AppWidgetManager.getInstance(this).getAppWidgetInfo(widgetId)?.provider?.className
        val trip = provider == TripTimeWidgetReceiver::class.java.name
        val snapshot = container.platformSnapshot.snapshot.value
        val places = if (trip) snapshot.frequents else snapshot.places
        val current = snapshot.place(container.widgetStore.placeFor(widgetId))
            ?: if (trip) TripTimeWidget.defaultPlace(places) else DeparturesWidget.defaultPlace(places)
        setContent {
            AppThemed(container) {
                ChoosePlace(
                    title = strings.t(if (trip) "platform.widget.choosePlace" else "platform.widget.chooseStop"),
                    places = places,
                    current = current,
                    empty = strings.t(if (snapshot.signedIn) "platform.widget.noPlaces" else "platform.widget.signIn"),
                    onClose = ::finish,
                    onPick = { place -> pick(widgetId, place) },
                )
            }
        }
    }

    private fun pick(widgetId: Int, place: SnapshotPlace) {
        container.widgetStore.setPlace(widgetId, place.id)
        setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
        container.scope.launch {
            WidgetRefreshWorker.schedule(applicationContext)
            WidgetRefreshWorker.refreshNow(applicationContext)
            DeparturesWidget().updateAll(applicationContext)
            TripTimeWidget().updateAll(applicationContext)
        }
        finish()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChoosePlace(
    title: String,
    places: List<SnapshotPlace>,
    current: SnapshotPlace?,
    empty: String,
    onClose: () -> Unit,
    onPick: (SnapshotPlace) -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    IconButton(onClick = onClose) { Icon(painterResource(R.drawable.ic_close), contentDescription = null) }
                },
            )
        },
    ) { padding ->
        if (places.isEmpty()) {
            EmptyState(empty, null, Modifier.padding(padding).fillMaxSize()) {
                Icon(painterResource(R.drawable.ic_bookmark), contentDescription = null)
            }
            return@Scaffold
        }
        LazyColumn(Modifier.padding(padding).fillMaxSize()) {
            items(places, key = { it.id }) { place ->
                CompactListRow(
                    headline = { Text(place.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    supporting = place.takeIf { it.label != it.name }?.let { { Text(it.name, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant) } },
                    trailing = { RadioButton(selected = place.id == current?.id, onClick = null) },
                    onClick = { onPick(place) },
                )
            }
        }
    }
}
