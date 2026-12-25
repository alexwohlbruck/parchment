package app.parchment.lib.command

import app.parchment.lib.shortcuts.ShortcutAction

/** The web's `COMMAND_CATEGORIES`, in their order, with their heading keys. */
enum class CommandCategory(val headingKey: String) {
    General("palette.categories.general"),
    Appearance("palette.categories.appearance"),
    Map("palette.categories.map"),
    Tools("palette.categories.tools"),
}

/** The web's `CommandName` ids the apps offer, in `COMMAND_ORDER`. */
object CommandId {
    const val SEARCH = "search"
    const val ASK = "ask"
    const val GOTO = "goto"
    const val TOGGLE_THEME = "toggleTheme"
    const val UPDATE_THEME_COLOR = "updateThemeColor"
    const val CHOOSE_MAP_ENGINE = "chooseMapEngine"
    const val MAP_PROJECTION = "mapProjection"
    const val MAP_STYLE = "mapStyle"
    const val OPEN_HOTKEYS_MENU = "openHotkeysMenu"
    const val UPDATE_LANGUAGE = "updateLanguage"
    const val TOGGLE_3D_BUILDINGS = "toggle3dBuildings"
    const val TOGGLE_3D_TERRAIN = "toggle3dTerrain"
    const val TOGGLE_3D_OBJECTS = "toggle3dObjects"
    const val MAP_SHADOWS = "mapShadows"
    const val TOGGLE_HD_ROADS = "toggleHdRoads"
    const val TOGGLE_MAP_LABELS = "toggleMapLabels"
    const val TOGGLE_MAP_CONTROL = "toggleMapControl"
    const val PLACE_ICON_STYLE = "placeIconStyle"
    const val TOGGLE_NORTH_UP_SNAP = "toggleNorthUpSnap"
    const val GRID_SNAP = "gridSnap"
    const val UPDATE_UNIT_SYSTEM = "updateUnitSystem"
    const val BATTERY_SAVER = "batterySaver"
    const val SIGN_OUT = "signOut"

    val ORDER = listOf(
        SEARCH, ASK, GOTO, TOGGLE_THEME, UPDATE_THEME_COLOR, CHOOSE_MAP_ENGINE, MAP_PROJECTION, MAP_STYLE, OPEN_HOTKEYS_MENU,
        UPDATE_LANGUAGE, TOGGLE_3D_BUILDINGS, TOGGLE_3D_TERRAIN, TOGGLE_3D_OBJECTS, MAP_SHADOWS, TOGGLE_HD_ROADS, TOGGLE_MAP_LABELS,
        TOGGLE_MAP_CONTROL, PLACE_ICON_STYLE, TOGGLE_NORTH_UP_SNAP, GRID_SNAP, UPDATE_UNIT_SYSTEM, BATTERY_SAVER, SIGN_OUT,
    )
}

/** How an argument's options draw: rows, or swatches for an accent. Search draws the search suggestions instead. */
enum class ArgumentKind { List, Color, Search }

/** One choice for a command's argument. [swatch] is an ARGB colour for [ArgumentKind.Color]. */
data class ArgumentOption(
    val value: String,
    val name: String,
    val description: String? = null,
    val icon: Int? = null,
    val swatch: Long? = null,
)

/** The value a command asks for before it runs, such as the page to go to (`CommandArgument`). */
data class CommandArgument(
    val name: String,
    val kind: ArgumentKind = ArgumentKind.List,
    val options: () -> List<ArgumentOption> = { emptyList() },
    /** The value in effect, marked in the list. */
    val selected: () -> String? = { null },
)

/**
 * A palette command (`Command`): [context] names the page a contextual one belongs to, [shortcut] the key from 24c's
 * table it shows. [run] gets the argument's value, or null for a command without one.
 */
data class Command(
    val id: String,
    val name: String,
    val icon: Int,
    val description: String? = null,
    val keywords: String? = null,
    val category: CommandCategory = CommandCategory.General,
    val context: String? = null,
    val shortcut: ShortcutAction? = null,
    val argument: CommandArgument? = null,
    val run: (String?) -> Unit,
)
