package app.parchment.lib.watch

import org.junit.Assert.*
import org.junit.Test

class WatchMapSceneTest {
    private val session = WatchSession("https://example.org", "unused", "", "", "alex")
    private val scene = WatchMapScene("https://example.org/", "charlotte", true, true, true, true, poi = false, indoor = false)
    private val context = WatchContext(account = WatchAccount("alex"), mapScene = scene)

    @Test fun pairedSceneRequiresSameAccountAndServer() {
        assertNull(context.pairedScene(null))
        assertNull(context.pairedScene(session.copy(handle = "other")))
        assertNull(context.pairedScene(session.copy(server = "https://other.example.org")))
        assertNull(context.copy(mapScene = null).pairedScene(session))
        assertEquals(scene, WatchCodec.context(WatchCodec.context(context))?.pairedScene(session))
    }
}
