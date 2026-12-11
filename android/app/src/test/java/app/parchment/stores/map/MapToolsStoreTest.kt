package app.parchment.stores.map

import app.parchment.types.Coordinates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private val p1 = Coordinates(37.7749, -122.4194)
private val p2 = Coordinates(37.7849, -122.4094)
private val p3 = Coordinates(37.7849, -122.4294)

class MapToolsStoreTest {
    @Test
    fun `switching tools clears the others' state`() {
        var isochroneCleared = 0
        val store = MapToolsStore { isochroneCleared++ }
        store.setActiveTool(MapTool.Measure)
        store.pushMeasureState(listOf(p1, p2))
        store.setActiveTool(MapTool.Radius)
        assertEquals(emptyList<Coordinates>(), store.state.value.measurePoints)
        assertFalse(store.state.value.canUndo)
        store.setRadiusCenter(p1)
        store.setRadiusEdge(p2, 1000.0)
        store.setActiveTool(MapTool.Measure)
        assertEquals(RadiusState(), store.state.value.radius)
        assertEquals(3, isochroneCleared)
        store.setActiveTool(MapTool.Isochrone)
        assertEquals(3, isochroneCleared)
    }

    @Test
    fun `undo and redo step through the history, back to empty`() {
        val store = MapToolsStore()
        store.pushMeasureState(listOf(p1))
        store.pushMeasureState(listOf(p1, p2))
        store.pushMeasureState(listOf(p1, p2, p3))
        store.measureUndo()
        assertEquals(listOf(p1, p2), store.state.value.measurePoints)
        store.measureUndo()
        store.measureUndo()
        assertEquals(emptyList<Coordinates>(), store.state.value.measurePoints)
        assertFalse(store.state.value.canUndo)
        store.measureRedo()
        store.measureRedo()
        assertEquals(listOf(p1, p2), store.state.value.measurePoints)
        store.pushMeasureState(listOf(p3))
        assertFalse(store.state.value.canRedo)
    }

    @Test
    fun `closed only when the last point repeats the first`() {
        val store = MapToolsStore()
        store.setMeasurePoints(listOf(p1, p2, p3))
        assertFalse(store.state.value.measureClosed)
        store.setMeasurePoints(listOf(p1, p2, p3, p1))
        assertTrue(store.state.value.measureClosed)
    }

    @Test
    fun `a null centre clears the circle, a new one keeps the edge`() {
        val store = MapToolsStore()
        store.setRadiusCenter(p1)
        store.setRadiusEdge(p2, 1000.0)
        store.setRadiusCenter(p3)
        assertEquals(p2, store.state.value.radius.edge)
        store.confirmRadius()
        store.setRadiusCenter(null)
        assertEquals(RadiusState(), store.state.value.radius)
        assertNull(store.state.value.radius.center)
    }

    @Test
    fun `moving the circle shifts its edge by the same amount`() {
        val store = MapToolsStore()
        store.setRadiusCenter(Coordinates(0.0, 0.0))
        store.setRadiusEdge(Coordinates(0.0, 1.0), 111_000.0)
        store.moveRadius(Coordinates(1.0, 1.0))
        assertEquals(Coordinates(1.0, 2.0), store.state.value.radius.edge)
        assertEquals(111_000.0, store.state.value.radius.meters, 0.0)
    }
}
