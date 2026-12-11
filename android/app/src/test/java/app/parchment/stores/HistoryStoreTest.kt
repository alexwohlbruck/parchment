package app.parchment.stores

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** `history.store.test.ts`: undo and redo walk back and forth, and the keys go to the newest scope, then the library. */
@OptIn(ExperimentalCoroutinesApi::class)
class HistoryStoreTest {
    private fun TestScope.store() = HistoryStore(backgroundScope) { it }

    @Test
    fun `undo and redo walk the recorded change back and forth`() = runTest {
        val history = store()
        var value = 1
        value = 2
        history.record("set 2", "back to 1", undo = { value = 1 }, redo = { value = 2 })
        assertEquals("general.undo", history.notice.value?.step?.label)
        history.undo()
        assertEquals(1, value)
        assertEquals("back to 1", history.notice.value?.message)
        assertEquals("general.redo", history.notice.value?.step?.label)
        history.redo()
        assertEquals(2, value)
        assertEquals("set 2", history.notice.value?.message)
        assertEquals("general.undo", history.notice.value?.step?.label)
    }

    @Test
    fun `a new change drops what was undone`() = runTest {
        val history = store()
        history.record("a", null, undo = {}, redo = {})
        history.undo()
        assertTrue(history.canRedo)
        history.record("b", null, undo = {}, redo = {})
        assertFalse(history.canRedo)
    }

    @Test
    fun `changes made while undoing are not recorded again`() = runTest {
        val history = store()
        history.record("a", null, undo = { history.record("echo", null, undo = {}) }, redo = {})
        history.undo()
        assertFalse(history.canUndo)
        assertTrue(history.canRedo)
    }

    @Test
    fun `a failed undo reports it and drops the change`() = runTest {
        val history = store()
        history.record("a", null, undo = { error("offline") }, redo = {})
        history.undo()
        assertTrue(history.notice.value!!.error)
        assertEquals("history.undoFailed", history.notice.value?.message)
        assertFalse(history.canUndo)
        assertFalse(history.canRedo)
    }

    @Test
    fun `a change without a redo offers no Redo once undone`() = runTest {
        val history = store()
        history.record("a", null, undo = {})
        history.undo()
        assertEquals("history.undone", history.notice.value?.message)
        assertNull(history.notice.value?.step)
    }

    @Test
    fun `keeps the newest fifty`() = runTest {
        val history = store()
        val undone = mutableListOf<Int>()
        repeat(55) { i -> history.record("$i", null, undo = { undone += i }) }
        repeat(60) { history.undo() }
        assertEquals((54 downTo 5).toList(), undone)
    }

    @Test
    fun `the undo keys go to the newest open scope, then back to the library`() = runTest {
        val history = store()
        var undone = 0
        history.record("a", null, undo = { undone++ }, redo = {})
        val calls = mutableListOf<String>()
        val releaseOuter = history.claim(HistoryScope(undo = { calls += "outer" }, redo = {}))
        val releaseInner = history.claim(HistoryScope(undo = { calls += "inner" }, redo = {}, allowInInput = true))
        assertTrue(history.undoKey())
        releaseInner()
        assertFalse(history.undoKey(inTextField = true))
        assertTrue(history.undoKey())
        releaseOuter()
        assertTrue(history.undoKey())
        runCurrent()
        assertEquals(listOf("inner", "outer"), calls)
        assertEquals(1, undone)
    }

    @Test
    fun `clearing at sign-out leaves nothing to undo`() = runTest {
        val history = store()
        history.record("a", null, undo = {}, redo = {})
        history.close()
        assertFalse(history.canUndo)
    }
}
