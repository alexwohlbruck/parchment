package app.parchment.stores

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class MapStoreStorageTest {
    @Test
    fun `a change made before the settings load keeps the stored 3D choices`() = runTest {
        val file = File.createTempFile("map", ".preferences_pb").apply { delete() }
        val seed = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        PreferenceDataStoreFactory.create(scope = seed) { file }.edit {
            it[stringPreferencesKey("map-settings")] = storedJson.encodeToString(MapSettings.serializer(), MapSettings(terrain3d = false, buildings3d = false, objects3d = false))
        }
        seed.cancel()
        advanceUntilIdle()

        val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        val store = MapStore(PreferenceStorage(PreferenceDataStoreFactory.create(scope = scope) { file }, scope))
        store.update { it.copy(compass = "never") }
        advanceUntilIdle()

        val settings = store.settings.value
        assertEquals("never", settings.compass)
        assertFalse(settings.terrain3d)
        assertFalse(settings.buildings3d)
        assertFalse(settings.objects3d)
        scope.cancel()
    }

    @Test
    fun `a trackpad setting stored before it synced carries over`() = runTest {
        for ((legacy, expected) in listOf("zoom" to "classic", "pan" to "natural")) {
            val file = File.createTempFile("map", ".preferences_pb").apply { delete() }
            val seed = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
            PreferenceDataStoreFactory.create(scope = seed) { file }.edit {
                it[stringPreferencesKey("map-settings")] = """{"mapStyle":"charlotte","trackpadScroll":"$legacy"}"""
            }
            seed.cancel()
            advanceUntilIdle()

            val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
            val store = MapStore(PreferenceStorage(PreferenceDataStoreFactory.create(scope = scope) { file }, scope))
            advanceUntilIdle()

            assertEquals(expected, store.settings.value.pointerGestures)
            assertEquals(null, store.settings.value.legacyTrackpadScroll)
            scope.cancel()
        }
    }
}
