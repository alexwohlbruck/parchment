package app.parchment.lib.watch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchCodecTest {
    @Test
    fun commandsRoundTripThroughTheirPaths() {
        val commands = listOf(
            WatchCommand.RequestSession("6f1c1f0e-8a77-4d3a-9b0e-2f7c1c2f9a11", "Pixel Watch 3", "0.1.0"),
            WatchCommand.StartGuidance(WatchDestination("Home", 40.75, -73.98, "home-1"), "walking"),
            WatchCommand.EndGuidance,
            WatchCommand.SetMuted(true),
            WatchCommand.RefreshContext,
            WatchCommand.WatchActive(false),
            WatchCommand.AddRecent(WatchRecent("search", "coffee", query = "coffee")),
            WatchCommand.RequestSnapshot(WatchSnapshotRequest("route-home-walking", 454, 454, true, route = listOf(listOf(-73.98, 40.75), listOf(-73.97, 40.76)))),
        )
        commands.forEach { command ->
            val message = WatchCodec.command("abc", command)
            assertEquals("/parchment/cmd/${command.name}/abc", message.path)
            assertEquals("abc" to command, WatchCodec.command(message.path, message.bytes))
        }
    }

    @Test
    fun unknownCommandsAndOtherPathsAreIgnored() {
        assertNull(WatchCodec.command("/parchment/cmd/teleport/1", "{}".toByteArray()))
        assertNull(WatchCodec.command("/parchment/context", "{}".toByteArray()))
        assertNull(WatchCodec.command("/parchment/cmd/setMuted/1", "not json".toByteArray()))
    }

    @Test
    fun repliesCarryTheirId() {
        val message = WatchCodec.reply("42", WatchReply(false, WatchError.needsPhone))
        assertEquals("/parchment/reply/42", message.path)
        assertEquals("42" to WatchReply(false, WatchError.needsPhone), WatchCodec.reply(message.path, message.bytes))
    }

    @Test
    fun contextFromANewerPhoneKeepsWhatItKnows() {
        val bytes = """{"version":2,"account":{"handle":"ada","pronouns":"she"},"frequents":[{"id":"h","name":"Home","lat":1.0,"lng":2.0,"kind":"home"}],"weather":{}}""".toByteArray()
        val context = WatchCodec.context(bytes)!!
        assertEquals(2, context.version)
        assertEquals("ada", context.account?.handle)
        assertEquals("home", context.frequents.single().kind)
    }

    @Test
    fun guidanceCuesUseTheSpecNames() {
        val state = WatchGuidanceState(active = true, headline = "Main St", cue = WatchCue(CueKind.GetOff, CueTurn.Other, "c1"), sentAt = 1)
        val text = WatchCodec.guidance(state).decodeToString()
        assertTrue(text, "\"kind\":\"getOff\"" in text)
        assertEquals(state, WatchCodec.guidance(text.toByteArray()))
    }

    @Test
    fun deviceIdIsAStableUuidPerNode() {
        val id = watchDeviceId("node-1")
        assertEquals(id, watchDeviceId("node-1"))
        assertTrue(Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}").matches(id))
        assertTrue(id != watchDeviceId("node-2"))
    }
}
