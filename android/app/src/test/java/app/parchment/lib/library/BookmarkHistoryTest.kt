package app.parchment.lib.library

import app.parchment.lib.i18n.Translate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BookmarkHistoryTest {
    private val t: Translate = Translate { key, named, _ ->
        if (named.isEmpty()) key else "$key " + named.entries.joinToString(",", "{", "}") { (k, v) -> "\"$k\":\"$v\"" }
    }
    private val names: (List<String>) -> String = { it.joinToString("+") }

    private fun state(collectionIds: List<String>, name: String = "Cafe", frequentType: String? = null) =
        SavedState(bookmark(id = "b", name = name, frequentType = frequentType), collectionIds)

    private fun say(from: SavedState?, to: SavedState?, undoing: Boolean = false) =
        describeSavedChange(from, to, undoing, t, names)

    @Test fun `keeps a bookmark that is filed or is a frequent`() {
        assertFalse(isKept(null))
        assertFalse(isKept(state(emptyList())))
        assertTrue(isKept(state(listOf("c"))))
        assertTrue(isKept(state(emptyList(), frequentType = "home")))
    }

    @Test fun `says removed when nothing keeps it`() {
        assertEquals("history.removed {\"name\":\"Cafe\"}", say(state(listOf("c")), state(emptyList())))
        assertEquals("history.removed {\"name\":\"Cafe\"}", say(state(listOf("c")), null))
    }

    @Test fun `says saved, naming the collection when there is one`() {
        assertEquals("history.savedTo {\"name\":\"Cafe\",\"collection\":\"a+b\"}", say(null, state(listOf("a", "b"))))
        assertEquals("history.saved {\"name\":\"Cafe\"}", say(null, state(emptyList(), frequentType = "home")))
    }

    @Test fun `says put back when undoing a removal`() {
        assertEquals("history.putBackIn {\"name\":\"Cafe\",\"collection\":\"a\"}", say(null, state(listOf("a")), true))
        assertEquals("history.putBack {\"name\":\"Cafe\"}", say(null, state(emptyList(), frequentType = "home"), true))
    }

    @Test fun `names what it was added to or removed from`() {
        assertEquals("history.addedTo {\"name\":\"Cafe\",\"collection\":\"b\"}", say(state(listOf("a")), state(listOf("a", "b"))))
        assertEquals("history.putBackIn {\"name\":\"Cafe\",\"collection\":\"b\"}", say(state(listOf("a")), state(listOf("a", "b")), true))
        assertEquals("history.removedFrom {\"name\":\"Cafe\",\"collection\":\"b\"}", say(state(listOf("a", "b")), state(listOf("a"))))
    }

    @Test fun `says updated when the filing did not change`() {
        assertEquals("history.updated {\"name\":\"Cafe\"}", say(state(listOf("a")), state(listOf("a"))))
        assertEquals("history.changedBack {\"name\":\"Cafe\"}", say(state(listOf("a")), state(listOf("a")), true))
    }

    @Test fun `falls back to the entity name for a nameless bookmark`() {
        assertEquals(
            "history.removed {\"name\":\"library.entities.bookmarks.title.singular\"}",
            say(state(listOf("a"), name = ""), null),
        )
    }
}
