package app.parchment.stores.integrations

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IntegrationsStoreTest {
    @Test fun settlesOnTheServersAnswerEvenWhenItIsEmpty() {
        val store = IntegrationsStore { null }
        assertFalse(store.settled.value)
        store.update(emptyList())
        assertTrue(store.settled.value)
        store.close()
        assertFalse(store.settled.value)
    }

    @Test fun settlesWhenTheServerCantBeAsked() {
        val store = IntegrationsStore { null }
        store.settle()
        assertTrue(store.settled.value)
    }
}
