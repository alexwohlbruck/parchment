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
import app.parchment.lib.widgets.leaveByRedrawAtMs
import app.parchment.lib.widgets.nearbyReloadDelayMs
import java.util.concurrent.TimeUnit

/**
 * The one job behind every widget (23d, 23i): every 15 minutes on a network, never in battery saver, it fetches what each
 * kind of widget on the home screen shows once, however many there are, then redraws them.
 */
class WidgetRefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as ParchmentApp).container
        if (!container.platformSnapshot.snapshot.value.signedIn) return Result.success()
        // A redraw fetches nothing, so it runs in battery saver too: a countdown left standing would be wrong.
        if (inputData.getBoolean(REDRAW_ONLY, false) || container.widgetStore.fixture) {
            container.widgetSurfaces.redraw()
            scheduleRedraw(applicationContext, container)
            return Result.success()
        }
        if (applicationContext.getSystemService(PowerManager::class.java).isPowerSaveMode) return Result.success()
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
            if (surfaces.nearby()) NearbyRefresh.refresh(context, container, now)
            if (surfaces.lineStatus()) LineStatusRefresh.refresh(container, now)
            if (surfaces.wantToGo()) WantToGoRefresh.refresh(context, container, now)
            if (surfaces.friends() || surfaces.aroundYou()) FriendsRefresh.refresh(container, now)
            if (surfaces.aroundYou() || surfaces.nearby()) AroundYouRefresh.refresh(context, container, now)
            if (surfaces.yourWeek()) WeekRefresh.refresh(container, now)
            val leaveByAt = if (surfaces.leaveBy()) LeaveByRefresh.refresh(context, container, now) else null
            surfaces.redraw()
            val cache = container.widgetStore.cache()
            val boardsIn = listOfNotNull(cache.nearby?.let { nearbyReloadDelayMs(it.stations, now) })
            (boardsIn + listOfNotNull(leaveByAt?.minus(now)?.coerceAtLeast(MIN_RELOAD_MS))).minOrNull()?.let { soon(context, it) }
            scheduleRedraw(context, container)
        }

        /** Leave by's words change each minute on their own; a redraw then is a re-render only, no fetch and no network. */
        private suspend fun scheduleRedraw(context: Context, container: AppContainer) {
            if (!container.widgetSurfaces.leaveBy()) return
            val now = System.currentTimeMillis()
            container.widgetStore.cache().leaveBy?.let { leaveByRedrawAtMs(it.plans, null, now) }?.let { redrawIn(context, it - now) }
        }

    }
}
