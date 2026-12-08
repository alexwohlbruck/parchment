package app.parchment.stores.vehicles

import app.parchment.lib.vehicles.Vehicles
import app.parchment.services.storage.AccountScoped
import app.parchment.services.storage.AccountSession
import app.parchment.services.vehicles.VehicleDraft
import app.parchment.services.vehicles.VehiclesService
import app.parchment.types.Coordinates
import app.parchment.types.UserVehicle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** A pick in progress: the vehicle whose location the next map tap sets, and what to call once it ends, saved or not. */
class VehiclePick(val vehicle: UserVehicle, val restore: () -> Unit)

/**
 * The web's vehicles.store.ts: the user's vehicles, cached in the account's `vehicles` document so trip planning and an
 * offline start have them, and the pick-on-map session that sets where one was left.
 */
class VehiclesStore(private val service: VehiclesService) : AccountScoped {
    private var session: AccountSession? = null

    private val _vehicles = MutableStateFlow<List<UserVehicle>>(emptyList())
    val vehicles: StateFlow<List<UserVehicle>> = _vehicles.asStateFlow()

    private val _loaded = MutableStateFlow(false)
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    private val _pick = MutableStateFlow<VehiclePick?>(null)
    val pick: StateFlow<VehiclePick?> = _pick.asStateFlow()

    /** Debug fixture: vehicles shown without a server; changes stay in memory. */
    var fixture: List<UserVehicle>? = null
        set(value) {
            field = value
            value?.let {
                _vehicles.value = it
                _loaded.value = true
            }
        }

    val activeVehicles get() = _vehicles.value.filter { it.isActive }

    fun vehicle(id: String) = _vehicles.value.firstOrNull { it.id == id }

    override suspend fun open(account: AccountSession) {
        session = account
        if (fixture != null) return
        val cached = account.documents.get(DOCUMENT)?.let { runCatching { json.decodeFromString(serializer, it) }.getOrNull() }.orEmpty()
        if (session === account) _vehicles.value = cached
    }

    override fun close() {
        cancelPick()
        session = null
        _vehicles.value = fixture.orEmpty()
        _loaded.value = fixture != null
    }

    /** A failure keeps the cached list. */
    suspend fun refresh() {
        val session = session ?: return
        if (fixture != null) return
        _loading.value = true
        try {
            val fresh = service.list(session.server)
            if (session === this.session) {
                set(fresh)
                _loaded.value = true
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        } finally {
            _loading.value = false
        }
    }

    suspend fun create(draft: VehicleDraft) {
        val session = session ?: return
        val vehicle = if (fixture != null) UserVehicle("v${_vehicles.value.size + 1}", draft.type, draft.energyType, draft.name)
        else service.create(session.server, draft)
        set(Vehicles.deactivatingOthers(_vehicles.value + vehicle, vehicle))
    }

    suspend fun update(id: String, draft: VehicleDraft) {
        val session = session ?: return
        val vehicle = if (fixture != null) vehicle(id)?.copy(type = draft.type, energyType = draft.energyType, name = draft.name) ?: return
        else service.update(session.server, id, draft)
        set(_vehicles.value.map { if (it.id == id) vehicle else it })
    }

    /** Deleting the active one promotes another, so the list is read again. */
    suspend fun delete(id: String) {
        val session = session ?: return
        if (fixture == null) service.delete(session.server, id)
        set(_vehicles.value.filter { it.id != id })
        refresh()
    }

    suspend fun activate(id: String) {
        val session = session ?: return
        if (fixture != null) {
            val target = vehicle(id)?.copy(isActive = true) ?: return
            return set(Vehicles.deactivatingOthers(_vehicles.value.map { if (it.id == id) target else it }, target))
        }
        service.activate(session.server, id)
        refresh()
    }

    /** The next map tap sets [vehicle]'s location; [restore] puts the screen back afterwards, saved or cancelled. */
    fun startPick(vehicle: UserVehicle, restore: () -> Unit) {
        cancelPick()
        _pick.value = VehiclePick(vehicle, restore)
    }

    fun cancelPick() {
        val pick = _pick.value ?: return
        _pick.value = null
        pick.restore()
    }

    /** Saves the tapped point; a failure keeps the pick open and is thrown for the caller to say. */
    suspend fun picked(point: Coordinates) {
        val pick = _pick.value ?: return
        val session = session ?: return
        val updated = if (fixture != null) pick.vehicle.copy(lastKnownLocation = point, locationSource = "manual", locationUpdatedAt = java.time.Instant.now().toString())
        else service.setLocation(session.server, pick.vehicle.id, point)
        set(_vehicles.value.map { if (it.id == updated.id) updated else it })
        cancelPick()
    }

    private fun set(next: List<UserVehicle>) {
        _vehicles.value = next
        if (fixture != null) return
        val session = session ?: return
        session.persist(DOCUMENT) { session.documents.put(DOCUMENT, json.encodeToString(serializer, next)) }
    }

    private companion object {
        const val DOCUMENT = "vehicles"
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val serializer = ListSerializer(UserVehicle.serializer())
    }
}
