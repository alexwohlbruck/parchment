package app.parchment.wear.services.glance

import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.util.Log
import androidx.core.content.edit
import androidx.wear.tiles.TileService
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceUpdateRequester
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.parchment.wear.complications.HomeComplicationService
import app.parchment.wear.complications.LeaveByComplicationService
import app.parchment.wear.complications.NearbyComplicationService
import app.parchment.wear.container
import app.parchment.wear.tiles.DeparturesTileService
import app.parchment.wear.tiles.PlacesTileService
import app.parchment.wear.widgets.DeparturesWidget
import app.parchment.wear.widgets.PlacesWidget
import kotlinx.coroutines.CancellationException
import java.util.concurrent.TimeUnit

/**
 * Which tiles and complications are on the watch, and the one job that refreshes them (31g): every 15 minutes while
 * any is active, never with none.
 */
object GlanceSurfaces {
    const val FRESHNESS_MS = 15 * 60_000L
    private const val WORK = "glance-refresh"
    private const val ACTIVE = "active"
    private const val WEAR_OS_7 = 37

    private fun prefs(context: Context) = context.getSharedPreferences("glance-surfaces", Context.MODE_PRIVATE)

    fun active(context: Context): Set<String> = prefs(context).getStringSet(ACTIVE, emptySet()).orEmpty()

    fun added(context: Context, id: String) {
        prefs(context).edit { putStringSet(ACTIVE, active(context) + id) }
        schedule(context)
    }

    fun removed(context: Context, id: String) {
        val left = active(context) - id
        prefs(context).edit { putStringSet(ACTIVE, left) }
        if (left.isEmpty()) WorkManager.getInstance(context).cancelUniqueWork(WORK)
    }

    private fun schedule(context: Context) {
        val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).setRequiresBatteryNotLow(true).build()
        val work = PeriodicWorkRequestBuilder<GlanceWorker>(FRESHNESS_MS, TimeUnit.MILLISECONDS).setConstraints(constraints).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, work)
    }

    /** Asks every tile, widget and complication to read the store again. */
    suspend fun updateAll(context: Context) {
        listOf(PlacesTileService::class.java, DeparturesTileService::class.java).forEach { TileService.getUpdater(context).requestUpdate(it) }
        listOf(LeaveByComplicationService::class.java, HomeComplicationService::class.java, NearbyComplicationService::class.java).forEach {
            ComplicationDataSourceUpdateRequester.create(context, ComponentName(context, it)).requestUpdateAll()
        }
        if (Build.VERSION.SDK_INT >= WEAR_OS_7) {
            listOf(PlacesWidget(), DeparturesWidget()).forEach { widget ->
                try {
                    widget.triggerUpdateAll(context)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w("GlanceSurfaces", "Widget update failed", e)
                }
            }
        }
    }
}

class GlanceWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        if (GlanceSurfaces.active(applicationContext).isEmpty()) return Result.success()
        applicationContext.container.glanceRefresh.refresh()
        return Result.success()
    }
}
