package app.parchment.stores.ask

import app.parchment.lib.ask.applyAskEvent
import app.parchment.lib.dashboard.AskUnseen
import app.parchment.lib.ask.failExchange
import app.parchment.lib.ask.isAskOffered
import app.parchment.lib.ask.startExchange
import app.parchment.lib.ask.threadExchanges
import app.parchment.types.AskAccess
import app.parchment.types.AskEvent
import app.parchment.types.AskExchange
import app.parchment.types.AskPoint
import app.parchment.types.AskStatus
import app.parchment.types.AskThread
import app.parchment.types.AskTripPlan
import app.parchment.types.Place
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class AskState(
    val access: AskAccess? = null,
    val exchanges: List<AskExchange> = emptyList(),
    val threadId: String? = null,
    val threadCreatedAt: Long = 0,
    /** How a question ended while Ask wasn't open, for the dashboard (30). */
    val unseen: AskUnseen? = null,
) {
    val current: AskExchange? get() = exchanges.lastOrNull()
    val isRunning: Boolean get() = current?.status == AskStatus.Running
    val isOffered: Boolean get() = isAskOffered(access)

    /** The places the latest answer cites, else its drafts that already sit somewhere. */
    val mapPlaces: List<Place>
        get() {
            val current = current ?: return emptyList()
            return if (current.places.isEmpty()) current.drafts.map { it.second }.filter { it.geometry != null } else current.places.map { it.place }
        }
}

/** The open conversation and the user's access (`ask.store.ts`). */
class AskStore(private val now: () -> Long = System::currentTimeMillis) {
    private val _state = MutableStateFlow(AskState())
    val state: StateFlow<AskState> = _state.asStateFlow()

    /** Ask's places and reach are on the map: Ask is open and nothing covers it. */
    val isOnMap = MutableStateFlow(false)

    /** Ask is in the back stack; a question that ends while it isn't is reported on the dashboard (30). */
    @Volatile var isOpen = false
        private set

    fun setAccess(access: AskAccess?) = _state.update { it.copy(access = access) }

    fun start(question: String, skill: String?, placeId: String?, point: AskPoint?, followUp: Boolean) = _state.update {
        val newThread = !followUp || it.threadId == null
        it.copy(
            exchanges = startExchange(it.exchanges, question, skill, placeId, point, followUp, now()),
            threadId = if (newThread) UUID.randomUUID().toString() else it.threadId,
            threadCreatedAt = if (newThread) now() else it.threadCreatedAt,
        )
    }

    fun apply(event: AskEvent) = _state.update { finishing(it, applyAskEvent(it.exchanges, event, now())) }

    fun fail(message: String) = _state.update { finishing(it, failExchange(it.exchanges, message, now())) }

    fun enter() {
        isOpen = true
        _state.update { it.copy(unseen = null) }
    }

    fun leave() {
        isOpen = false
    }

    private fun finishing(state: AskState, exchanges: List<AskExchange>): AskState {
        val ended = exchanges.lastOrNull()?.status?.takeIf { state.isRunning && !isOpen && it != AskStatus.Running }
        val unseen = when (ended) {
            AskStatus.Error -> AskUnseen.Error
            AskStatus.Done -> AskUnseen.Done
            else -> state.unseen
        }
        return state.copy(exchanges = exchanges, unseen = unseen)
    }

    fun setPlan(exchangeId: String, plan: AskTripPlan) = _state.update { state ->
        state.copy(exchanges = state.exchanges.map { if (it.id == exchangeId) it.copy(plan = plan) else it })
    }

    /** Stop: the running exchange goes, and its question comes back for the composer. */
    fun removeRunning(): String? {
        val current = _state.value.current?.takeIf { it.status == AskStatus.Running } ?: return null
        _state.update { it.copy(exchanges = it.exchanges.dropLast(1)) }
        return current.question
    }

    /** Reopens a saved conversation without asking anything; follow-ups go into the same thread. */
    fun restore(thread: AskThread) = _state.update {
        it.copy(exchanges = threadExchanges(thread), threadId = thread.id, threadCreatedAt = thread.createdAt)
    }

    fun reset() = _state.update { it.copy(exchanges = emptyList(), threadId = null, unseen = null) }
}
