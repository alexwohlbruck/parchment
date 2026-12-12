package app.parchment.wear.views.place

import app.parchment.lib.i18n.Translate
import app.parchment.lib.library.CreateBookmarkParams
import app.parchment.lib.watch.WatchPlace
import app.parchment.types.Place
import app.parchment.wear.lib.place.PlacePage
import app.parchment.wear.lib.place.SaveTarget
import app.parchment.wear.lib.place.bookmarkParams
import app.parchment.wear.lib.place.placePage
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class SaveState { Idle, Saving, Saved, Failed }

data class PlaceUi(val page: PlacePage, val loading: Boolean = true, val details: Place? = null, val save: SaveState = SaveState.Idle)

/** A place page (31o): the row's name at once, then the details; Save files it where the user picks. */
class PlaceViewModel(
    private val scope: CoroutineScope,
    val place: WatchPlace,
    private val details: suspend (WatchPlace) -> Place?,
    private val save: suspend (CreateBookmarkParams, SaveTarget) -> Unit,
    private val translate: Translate,
) {
    private val _ui = MutableStateFlow(PlaceUi(placePage(place, null, translate)))
    val ui: StateFlow<PlaceUi> = _ui.asStateFlow()

    init {
        scope.launch {
            val found = try {
                details(place)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            _ui.update { it.copy(page = placePage(place, found, translate), loading = false, details = found) }
        }
    }

    /** Null when the place has nothing to save it by. */
    val saveable: Boolean get() = bookmarkParams(place, _ui.value.details) != null

    fun save(target: SaveTarget) {
        val fields = bookmarkParams(place, _ui.value.details) ?: return
        _ui.update { it.copy(save = SaveState.Saving) }
        scope.launch {
            val outcome = try {
                save(fields, target)
                SaveState.Saved
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                SaveState.Failed
            }
            _ui.update { it.copy(save = outcome) }
        }
    }

    fun saveSeen() = _ui.update { it.copy(save = SaveState.Idle) }
}
