package app.parchment.stores.map

import app.parchment.types.AttributedValue
import app.parchment.types.Coordinates
import app.parchment.types.Place
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MapContextMenuStoreTest {
    private val first = Coordinates(35.0, -80.0)
    private val second = Coordinates(36.0, -81.0)
    private fun place(name: String) = Place(id = name, name = AttributedValue<String?>(name, "test"), externalIds = mapOf("osm" to "node/$name"))

    @Test fun `drops a late answer for a spot that was replaced`() = runTest(UnconfinedTestDispatcher()) {
        val answers = mapOf(first to CompletableDeferred<Place?>(), second to CompletableDeferred())
        val store = MapContextMenuStore(backgroundScope, { answers.getValue(it).await() }, { _, _ -> null })
        store.open(first, 0f, 0f, ContextPresentation.Sheet)
        store.open(second, 0f, 0f, ContextPresentation.Sheet)
        answers.getValue(first).complete(place("old"))
        assertTrue(store.state.value!!.spot.geocoding)
        answers.getValue(second).complete(place("new"))
        val spot = store.state.value!!.spot
        assertEquals("new", spot.name)
        assertEquals(second, spot.point)
        assertFalse(spot.geocoding)
    }

    @Test fun `a failed lookup leaves no name and keeps the words`() = runTest(UnconfinedTestDispatcher()) {
        val store = MapContextMenuStore(backgroundScope, { error("offline") }, { _, _ -> "a.b.c" })
        store.open(first, 0f, 0f, ContextPresentation.Pointer)
        val spot = store.state.value!!.spot
        assertNull(spot.name)
        assertFalse(spot.geocoding)
        assertEquals("a.b.c", spot.words)
    }

    @Test fun `close forgets the spot`() = runTest(UnconfinedTestDispatcher()) {
        val store = MapContextMenuStore(backgroundScope, { null }, { _, _ -> null })
        store.open(first, 0f, 0f, ContextPresentation.Sheet)
        store.close()
        assertNull(store.state.value)
    }
}
