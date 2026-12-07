package app.parchment.lib.library

import app.parchment.lib.place.Translate
import app.parchment.types.Bookmark

// The web's lib/library/bookmark-history.ts.

/** A bookmark as undo puts it back: its row and where it is filed. Null when it isn't saved. */
data class SavedState(val bookmark: Bookmark, val collectionIds: List<String>)

/** The server keeps a bookmark only while it is filed somewhere or is a frequent. */
fun isKept(state: SavedState?): Boolean =
    state != null && (state.collectionIds.isNotEmpty() || !state.bookmark.frequentType.isNullOrEmpty())

/** A change from one state to another, in words: "Added X to Coffee". */
fun describeSavedChange(
    from: SavedState?,
    to: SavedState?,
    undoing: Boolean,
    t: Translate,
    collectionNames: (List<String>) -> String,
): String {
    val name = (to ?: from)?.bookmark?.name?.takeIf { it.isNotEmpty() }
        ?: t("library.entities.bookmarks.title.singular", emptyMap())
    fun say(key: String, collectionIds: List<String>? = null) = t(
        key,
        if (collectionIds == null) mapOf("name" to name) else mapOf("name" to name, "collection" to collectionNames(collectionIds)),
    )
    if (to == null || !isKept(to)) return say("history.removed")
    val added = to.collectionIds.filter { from?.collectionIds?.contains(it) != true }
    val removed = from?.collectionIds.orEmpty().filter { it !in to.collectionIds }
    if (!isKept(from)) {
        return when {
            undoing && added.isNotEmpty() -> say("history.putBackIn", added)
            undoing -> say("history.putBack")
            added.isNotEmpty() -> say("history.savedTo", added)
            else -> say("history.saved")
        }
    }
    if (added.isNotEmpty()) return say(if (undoing) "history.putBackIn" else "history.addedTo", added)
    if (removed.isNotEmpty()) return say("history.removedFrom", removed)
    return say(if (undoing) "history.changedBack" else "history.updated")
}
