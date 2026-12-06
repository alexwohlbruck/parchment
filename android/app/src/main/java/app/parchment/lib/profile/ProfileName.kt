package app.parchment.lib.profile

const val MAX_NAME_LENGTH = 64

/** Whether either field differs, untrimmed, from the saved name. */
fun nameDirty(first: String, last: String, savedFirst: String?, savedLast: String?) =
    first != (savedFirst ?: "") || last != (savedLast ?: "")

/** At least one field filled in, neither over [MAX_NAME_LENGTH] once trimmed. */
fun nameValid(first: String, last: String): Boolean {
    val f = first.trim()
    val l = last.trim()
    return (f.isNotEmpty() || l.isNotEmpty()) && f.length <= MAX_NAME_LENGTH && l.length <= MAX_NAME_LENGTH
}

fun trimmedOrNull(s: String) = s.trim().ifEmpty { null }
