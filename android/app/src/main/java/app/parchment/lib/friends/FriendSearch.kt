package app.parchment.lib.friends

import app.parchment.lib.identity.Handle
import app.parchment.types.Friendship

/** Friends not yet in [excludedHandles] whose handle or name contains [query]; none for a blank query. */
fun matchingFriends(friends: List<Friendship>, excludedHandles: List<String>, query: String): List<Friendship> {
    val term = query.trim().lowercase()
    if (term.isEmpty()) return emptyList()
    val excluded = excludedHandles.map(Handle::canonical).toSet()
    return friends.filter { friend ->
        Handle.canonical(friend.friendHandle) !in excluded &&
            (friend.friendHandle.lowercase().contains(term) || friend.friendName?.lowercase()?.contains(term) == true)
    }
}
