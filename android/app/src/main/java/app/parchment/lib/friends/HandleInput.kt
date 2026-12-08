package app.parchment.lib.friends

/** `AddFriendDialog`'s `isValidHandle`, trimmed first: exactly one `@`, with at least 3 characters each side. */
fun isValidHandleInput(text: String): Boolean {
    val parts = text.trim().split('@')
    return parts.size == 2 && parts[0].length >= 3 && parts[1].length >= 3
}
