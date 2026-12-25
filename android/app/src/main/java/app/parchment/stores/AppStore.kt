package app.parchment.stores

import androidx.datastore.preferences.core.stringPreferencesKey
import app.parchment.lib.place.FloorNumbering
import app.parchment.lib.units.deviceUsesMetric
import kotlinx.coroutines.flow.StateFlow

enum class UnitSystem(val id: String) {
    Metric("metric"), Imperial("imperial");

    companion object {
        fun from(id: String?) = entries.find { it.id == id }
    }
}

/** Where the dashboard sheet rests at launch (`startIndex`). */
enum class HomeSheetStart(val id: String) {
    Search("search"), Library("library");

    companion object {
        fun from(id: String?) = entries.find { it.id == id }
    }
}

/** App-wide choices, under the web's `app.store` names. */
class AppStore(storage: PreferenceStorage) {
    private val units = storage.persisted(UNIT_SYSTEM, read = { UnitSystem.from(it) ?: deviceUnits() }, write = { it.id })
    val unitSystem: StateFlow<UnitSystem> = units.flow

    fun setUnitSystem(system: UnitSystem) {
        units.value = system
    }

    private val sheetStart = storage.persisted(HOME_SHEET_START, read = { HomeSheetStart.from(it) ?: HomeSheetStart.Search }, write = { it.id })
    val homeSheetStart: StateFlow<HomeSheetStart> = sheetStart.flow

    fun setHomeSheetStart(start: HomeSheetStart) {
        sheetStart.value = start
    }

    private val floors = storage.persisted(FLOOR_NUMBERING, read = { FloorNumbering.from(it) ?: FloorNumbering.ZeroBased }, write = { it.id })
    val floorNumbering: StateFlow<FloorNumbering> = floors.flow

    fun setFloorNumbering(numbering: FloorNumbering) {
        floors.value = numbering
    }

    private companion object {
        val UNIT_SYSTEM = stringPreferencesKey("unit-system")
        val HOME_SHEET_START = stringPreferencesKey("home-sheet-start")
        val FLOOR_NUMBERING = stringPreferencesKey("floor-numbering")

        fun deviceUnits() = if (deviceUsesMetric()) UnitSystem.Metric else UnitSystem.Imperial
    }
}
