package app.parchment.stores.map

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import app.parchment.lib.map.MapEngineId
import app.parchment.stores.MapStore
import app.parchment.stores.PreferenceStorage
import java.io.File
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The web's `ressel-access.test.ts`, and the switching rules of its `map.service.ts`. */
@OptIn(ExperimentalCoroutinesApi::class)
class MapEngineStoreTest {
    private class Fixture(test: TestScope, built: Boolean = true) {
        val scope = test.backgroundScope
        val mapStore = MapStore(PreferenceStorage(PreferenceDataStoreFactory.create(scope = scope) { File.createTempFile("map", ".preferences_pb").apply { delete() } }, scope))
        var failures = 0
        val store = MapEngineStore(scope, mapStore, built) { failures++ }
        val saved get() = mapStore.settings.value.engine

        fun saveRessel() = mapStore.update { it.copy(engine = "ressel") }
    }

    @Test
    fun `starts with Ressel without waiting for an account`() = runTest {
        val f = Fixture(this)
        assertTrue(f.store.offered.value)
        assertEquals(MapEngineId.Ressel, f.store.engine.value)
        runCurrent()
        assertEquals(MapEngineId.Ressel, f.store.engine.value)
        assertEquals("ressel", f.saved)
    }

    @Test
    fun `a saved MapLibre choice survives a restart with Ressel available`() = runTest {
        val f = Fixture(this)
        f.store.choose(MapEngineId.MapLibre)
        runCurrent()
        val restarted = MapEngineStore(f.scope, f.mapStore, true) {}
        assertEquals(MapEngineId.MapLibre, restarted.engine.value)
        runCurrent()
        assertEquals(MapEngineId.MapLibre, restarted.engine.value)
        assertTrue(restarted.offered.value)
    }

    @Test
    fun `is not offered by a build without the engine`() = runTest {
        val f = Fixture(this, built = false)
        f.saveRessel()
        runCurrent()
        assertEquals("ressel", f.saved)
        assertFalse(f.store.offered.value)
        assertEquals(MapEngineId.MapLibre, f.store.engine.value)
    }

    @Test
    fun `cannot be chosen where it is not offered`() = runTest {
        val f = Fixture(this, built = false)
        f.store.choose(MapEngineId.MapLibre)
        runCurrent()
        f.store.choose(MapEngineId.Ressel)
        runCurrent()
        assertEquals("maplibre", f.saved)
    }

    @Test
    fun `a failed start says so once and goes back to MapLibre until Ressel is chosen again`() = runTest {
        val f = Fixture(this)
        runCurrent()
        f.store.choose(MapEngineId.Ressel)
        runCurrent()
        f.store.resselFailed()
        f.store.resselFailed()
        runCurrent()
        assertEquals(1, f.failures)
        assertEquals(MapEngineId.MapLibre, f.store.engine.value)
        assertEquals("maplibre", f.saved)
        assertTrue(f.store.offered.value)
        f.store.choose(MapEngineId.Ressel)
        runCurrent()
        assertEquals(MapEngineId.Ressel, f.store.engine.value)
    }
}
