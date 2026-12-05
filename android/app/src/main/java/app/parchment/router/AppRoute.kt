package app.parchment.router

/**
 * Route names, matching the web's `AppRoute` values; [PASSKEYS] is a section of the web's account page.
 * Only some are registered in [AppNavHost] so far, and [SIGNIN] is shown in place of the shell by `App`.
 */
enum class AppRoute(val id: String) {
    SIGNIN("signin"),
    MAP("map"),
    PLACE("place"),
    PLACE_COORDS("place-coords"),
    MY_LOCATION("my-location"),
    SEARCH_RESULTS("search-results"),
    DIRECTIONS("directions"),
    TRIP("trip"),
    GUIDANCE("guidance"),
    ASK("ask"),
    LIBRARY("library"),
    LIBRARY_COLLECTIONS("library-collections"),
    LIBRARY_ROUTES("library-routes"),
    LIBRARY_LAYERS("library-layers"),
    LIBRARY_CANVASES("library-canvases"),
    COLLECTION("collection"),
    TIMELINE("timeline"),
    OFFLINE_MAPS("offline-maps"),
    SETTINGS("settings"),
    ACCOUNT("account"),
    PASSKEYS("passkeys"),
    BEHAVIOR("behavior"),
    NAVIGATION_SETTINGS("navigation"),
    APPEARANCE("appearance"),
    SERVER("server"),
    CONNECTIONS("connections"),
    INTEGRATIONS("integrations"),
    DEVELOPER("developer");

    /** Pages that open inside Settings. */
    val isSettingsPage: Boolean
        get() = this in setOf(ACCOUNT, PASSKEYS, BEHAVIOR, NAVIGATION_SETTINGS, APPEARANCE, SERVER, CONNECTIONS, INTEGRATIONS, DEVELOPER)

    companion object {
        fun from(id: String?): AppRoute? = entries.find { it.id == id }
    }
}
