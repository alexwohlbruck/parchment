package app.parchment.services.widgets

import android.content.Context
import android.os.PowerManager
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import app.parchment.AppContainer
import app.parchment.ParchmentApp
import app.parchment.lib.directions.ESTIMATE_MODES
import app.parchment.lib.preferences.forEstimates
import app.parchment.lib.widgets.StopBoard
import app.parchment.lib.widgets.TripTime
import app.parchment.lib.widgets.departuresReloadDelayMs
import app.parchment.lib.widgets.leaveByChanges
import app.parchment.lib.widgets.upcomingPlans
import app.parchment.lib.widgets.tripTimeDue
import app.parchment.lib.widgets.widgetDepartures
import app.parchment.services.system.lastKnownLocation
import app.parchment.types.Coordinates
import app.parchment.types.SelectedMode
import java.net.URLEncoder
import java.time.Instant
import java.time.LocalTime
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonElement

/**
 * The one job behind every widget (23d): every 15 minutes on a network, never in battery saver, it fetches each distinct
 * stop's departures and each due trip time once, however many widgets show them, then redraws the widgets.
 */
class WidgetRefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as ParchmentApp).container
        if (!container.platformSnapshot.snapshot.value.signedIn) return Result.success()
        if (applicationContext.getSystemService(PowerManager::class.java).isPowerSaveMode) return Result.success()
        if (inputData.getBoolean(REDRAW_ONLY, false) || container.widgetStore.fixture) {
            container.widgetSurfaces.redraw()
            return Result.success()
        }
        refresh(applicationContext, container)
        return Result.success()
    }

    companion object {
        private const val PERIODIC = "widgets"
        private const val SOON = "widgets-soon"
        private const val REDRAW = "widgets-redraw"
        private const val REDRAW_ONLY = "redraw-only"
        private const val PERIOD_MINUTES = 15L
        private const val MIN_RELOAD_MS = 60_000L

        private val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).setRequiresBatteryNotLow(true).build()

        /** Keeps the periodic job while any widget exists, and drops it when the last one goes; true while there are widgets. */
        suspend fun schedule(context: Context): Boolean {
            val work = WorkManager.getInstance(context)
            if (!(context.applicationContext as ParchmentApp).container.widgetSurfaces.any()) {
                work.cancelUniqueWork(PERIODIC)
                work.cancelUniqueWork(SOON)
                return false
            }
            work.enqueueUniquePeriodicWork(
                PERIODIC,
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<WidgetRefreshWorker>(PERIOD_MINUTES, TimeUnit.MINUTES).setConstraints(constraints).build(),
            )
            return true
        }

        /** A fetch now, as a widget's Refresh or the app coming to the front asks. */
        fun refreshNow(context: Context) = soon(context, 0)

        private fun soon(context: Context, delayMs: Long) {
            WorkManager.getInstance(context).enqueueUniqueWork(
                SOON,
                ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<WidgetRefreshWorker>().setInitialDelay(delayMs, TimeUnit.MILLISECONDS).setConstraints(constraints).build(),
            )
        }

        /** Redraws without fetching, when what a widget says changes on its own (Leave by turning to *Leave now*). */
        private fun redrawIn(context: Context, delayMs: Long) {
            WorkManager.getInstance(context).enqueueUniqueWork(
                REDRAW,
                ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<WidgetRefreshWorker>().setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
                    .setInputData(workDataOf(REDRAW_ONLY to true)).build(),
            )
        }

        suspend fun refresh(context: Context, container: AppContainer) {
            val now = System.currentTimeMillis()
            val surfaces = container.widgetSurfaces
            val stops = surfaces.stops()
            stops.forEach { place ->
                val departures = fetch { departures(container, Coordinates(place.lat, place.lng)) } ?: return@forEach
                container.widgetStore.update { it.copy(boards = it.boards + (place.id to StopBoard(now, departures))) }
            }
            val trips = surfaces.trips()
            val here = lastKnownLocation(context)?.let { Coordinates(it.latitude, it.longitude) }
            val cache = container.widgetStore.cache()
            if (here != null) trips.filter { tripTimeDue(cache.trips[it.id], now, LocalTime.now().hour) }.forEach { place ->
                val mode = container.directionsStore.state.value.selectedMode.takeIf { it in ESTIMATE_MODES } ?: SelectedMode.DRIVING
                val seconds = fetch {
                    container.directionsService.estimates(
                        listOf(here, Coordinates(place.lat, place.lng)), listOf(mode),
                        container.navigationPreferencesStore.routing.value.forEstimates(listOf(mode)), null,
                    )[mode]
                }
                container.widgetStore.update { it.copy(trips = it.trips + (place.id to TripTime(now, seconds, mode))) }
            }
            val leaveByAt = if (surfaces.leaveBy()) LeaveByRefresh.refresh(context, container, now) else null
            surfaces.redraw()
            val boardsIn = container.widgetStore.cache().boards.values.mapNotNull { departuresReloadDelayMs(it.departures, now) }
            (boardsIn + listOfNotNull(leaveByAt?.minus(now)?.coerceAtLeast(MIN_RELOAD_MS))).minOrNull()?.let { soon(context, it) }
            container.widgetStore.cache().leaveBy?.let { leaveBy ->
                upcomingPlans(leaveBy.plans, null, now).firstOrNull()?.let { leaveByChanges(it.leaveMs, now).firstOrNull() }
            }?.let { redrawIn(context, it - now) }
        }

        private suspend fun departures(container: AppContainer, at: Coordinates) = widgetDepartures(
            container.api.get<JsonElement>(
                "/transit/departures?" + listOf("lat" to at.lat, "lng" to at.lng, "radius" to 50, "n" to 8, "time" to Instant.now())
                    .joinToString("&") { (k, v) -> "$k=${URLEncoder.encode(v.toString(), Charsets.UTF_8)}" },
            ),
        )

        private suspend fun <T> fetch(block: suspend () -> T): T? = try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }
}
