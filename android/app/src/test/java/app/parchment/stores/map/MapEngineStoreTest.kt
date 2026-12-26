package app.parchment.stores.map

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import app.parchment.lib.map.MapEngineId
import app.parchment.stores.MapStore
import app.parchment.stores.PreferenceStorage
import app.parchment.types.PermissionId
import java.io.File
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private val RESSEL = setOf(PermissionId.MAP_RESSEL_ENGINE.id)

/** The web's `ressel-access.test.ts`, and the switching rules of its `map.service.ts`. */
@OptIn(ExperimentalCoroutinesApi::class)
class MapEngineStoreTest {
    private class Fixture(test: TestScope, granted: Set<String>, built: Boolean = true) {
        val permissions = MutableStateFlow(granted)
        val scope = test.backgroundScope
        val mapStore = MapStore(PreferenceStorage(PreferenceDataStoreFactory.create(scope = scope) { File.createTempFile("map", ".preferences_pb").apply { delete() } }, scope))
        var failures = 0
        var guidanceNotices = 0
        val store = MapEngineStore(scope, mapStore, permissions, built, onGuidance = { guidanceNotices++ }) { failures++ }
        val saved get() = mapStore.settings.value.engine

        fun saveRessel() = mapStore.update { it.copy(engine = "ressel") }
    }

    @Test
    fun `offers the engine to an account with its permission`() = runTest {
        val f = Fixture(this, RESSEL)
        runCurrent()
        assertTrue(f.store.offered.value)
        assertEquals(MapEngineId.MapLibre, f.store.engine.value)
        f.store.choose(MapEngineId.Ressel)
        runCurrent()
        assertEquals(MapEngineId.Ressel, f.store.engine.value)
        assertEquals("ressel", f.saved)
    }

    @Test
    fun `gives a signed-out person and an account with every other permission MapLibre, even with Ressel saved`() = runTest {
        for (granted in listOf(emptySet(), PermissionId.entries.map { it.id }.toSet() - RESSEL)) {
            val f = Fixture(this, granted)
            f.saveRessel()
            runCurrent()
            assertEquals("ressel", f.saved)
            assertFalse(f.store.offered.value)
            assertEquals(MapEngineId.MapLibre, f.store.engine.value)
        }
    }

    @Test
    fun `is not offered by a build without the engine`() = runTest {
        val f = Fixture(this, RESSEL, built = false)
        f.saveRessel()
        runCurrent()
        assertEquals("ressel", f.saved)
        assertFalse(f.store.offered.value)
        assertEquals(MapEngineId.MapLibre, f.store.engine.value)
    }

    @Test
    fun `is known only once the engine follows from the stored choice and the last permissions`() = runTest {
        val file = File.createTempFile("map", ".preferences_pb").apply { delete() }
        val data = PreferenceDataStoreFactory.create(scope = backgroundScope) { file }
        MapStore(PreferenceStorage(data, backgroundScope)).update { it.copy(engine = "ressel") }
        data.data.first { it.asMap().isNotEmpty() }

        val store = MapEngineStore(backgroundScope, MapStore(PreferenceStorage(data, backgroundScope)), MutableStateFlow(RESSEL), built = true) {}
        store.awaitKnown()
        assertEquals(MapEngineId.Ressel, store.engine.value)
    }

    @Test
    fun `says that guidance changes the map only while Ressel draws it`() = runTest {
        val f = Fixture(this, RESSEL)
        runCurrent()
        f.store.guidanceStarted()
        assertEquals(0, f.guidanceNotices)
        f.store.choose(MapEngineId.Ressel)
        runCurrent()
        f.store.guidanceStarted()
        assertEquals(1, f.guidanceNotices)
        assertEquals(MapEngineId.Ressel, f.store.engine.value)
    }

    @Test
    fun `cannot be chosen where it is not offered`() = runTest {
        val f = Fixture(this, emptySet())
        runCurrent()
        f.store.choose(MapEngineId.Ressel)
        runCurrent()
        assertEquals("maplibre", f.saved)
    }

    @Test
    fun `a saved choice waits for the permissions to load`() = runTest {
        val f = Fixture(this, emptySet())
        f.saveRessel()
        runCurrent()
        assertEquals("ressel", f.saved)
        f.permissions.value = RESSEL
        runCurrent()
        assertEquals(MapEngineId.Ressel, f.store.engine.value)
    }

    @Test
    fun `goes back to MapLibre when the permission is taken away, and stays there when it returns`() = runTest {
        val f = Fixture(this, RESSEL)
        runCurrent()
        f.store.choose(MapEngineId.Ressel)
        runCurrent()
        assertEquals(MapEngineId.Ressel, f.store.engine.value)
        f.permissions.value = emptySet()
        runCurrent()
        assertEquals(MapEngineId.MapLibre, f.store.engine.value)
        assertEquals("maplibre", f.saved)
        f.permissions.value = RESSEL
        runCurrent()
        assertEquals(MapEngineId.MapLibre, f.store.engine.value)
        assertEquals(0, f.failures)
    }

    @Test
    fun `a failed start says so once and goes back to MapLibre until Ressel is chosen again`() = runTest {
        val f = Fixture(this, RESSEL)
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
