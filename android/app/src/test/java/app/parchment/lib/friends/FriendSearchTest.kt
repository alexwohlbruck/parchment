package app.parchment.lib.friends

import app.parchment.types.Friendship
import org.junit.Assert.assertEquals
import org.junit.Test

class FriendSearchTest {
    private val friends = listOf(
        Friendship("1", friendHandle = "ana@parchment.app", friendName = "Ana Silva"),
        Friendship("2", friendHandle = "bo@other.app"),
    )

    @Test
    fun matchesNamesAndHandlesLeavingOutPeopleAlreadyShared() {
        assertEquals(listOf("ana@parchment.app"), matchingFriends(friends, emptyList(), "silva").map { it.friendHandle })
        assertEquals(listOf("bo@other.app"), matchingFriends(friends, emptyList(), "OTHER").map { it.friendHandle })
        assertEquals(emptyList<Friendship>(), matchingFriends(friends, listOf("ANA@parchment.app"), "ana"))
        assertEquals(emptyList<Friendship>(), matchingFriends(friends, emptyList(), "  "))
    }
}
