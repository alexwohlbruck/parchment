package app.parchment.services.guidance

import android.content.Context
import android.os.PowerManager

/** Renewed while held, so a lock the app loses track of still lets go. */
private const val HOLD_MS = 60 * 60_000L

/**
 * A partial wake lock for a ride out of GPS reach. With the screen off and no fixes arriving, nothing else wakes the
 * processor: motion samples are dropped and the guidance tick stops, so no station stop is sensed.
 */
class RideWakeLock(context: Context) {
    private val lock = context.getSystemService(PowerManager::class.java)
        ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "parchment:ride")
        ?.apply { setReferenceCounted(false) }

    fun hold(awake: Boolean) {
        val lock = lock ?: return
        if (awake && !lock.isHeld) lock.acquire(HOLD_MS)
        else if (!awake && lock.isHeld) lock.release()
    }
}
