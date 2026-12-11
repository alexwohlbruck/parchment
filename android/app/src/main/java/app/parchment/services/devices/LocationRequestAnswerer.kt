package app.parchment.services.devices

import android.content.Context
import app.parchment.stores.devices.DevicesStore
import app.parchment.stores.friends.LocationSharingStore
import kotlinx.coroutines.CancellationException

/**
 * 20h-c *The device's answer*, from a push, a realtime `location:requested` or a locate: resolve the id, pick a fix
 * under the power rules, send it to friends when this is the primary, then report it to the user's own devices.
 */
class LocationRequestAnswerer(
    private val context: Context,
    private val service: DevicesService,
    private val devices: DevicesStore,
    private val sharing: LocationSharingStore,
    private val server: () -> String?,
) {
    private val ledger = RequestLedger(context)

    suspend fun answer(requestId: String) {
        if (!ledger.claim(requestId)) return
        val server = server() ?: return
        val request = try {
            service.resolveRequest(server, requestId)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return
        }
        val tier = sharing.broadcaster
        val location = DeviceLocator.fix(context, tier.isStill, tier.isMoving, ledger) ?: return
        val fix = DeviceLocator.data(location)
        if (devices.isThisPrimary) sharing.answer(fix, request.viewers, requestId)
        devices.send(fix)
    }
}
