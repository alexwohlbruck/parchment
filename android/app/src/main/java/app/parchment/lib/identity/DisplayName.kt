package app.parchment.lib.identity

import app.parchment.types.Friendship

// The web's lib/identity/display-name.ts.

/** The friend's own name, or the alias part of their handle when they have none. */
fun friendDisplayName(friend: Friendship): String = friend.friendName?.takeIf { it.isNotEmpty() } ?: Handle.alias(friend.friendHandle)

/** Two letters for a missing avatar: the first of each of two words, or the first two. */
fun nameInitials(name: String): String {
    val words = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    return when {
        words.isEmpty() -> "?"
        words.size >= 2 -> "${words[0][0]}${words[1][0]}".uppercase()
        else -> words[0].take(2).uppercase()
    }
}
