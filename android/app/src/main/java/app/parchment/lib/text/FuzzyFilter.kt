package app.parchment.lib.text

// The web's lib/fuzzy-filter.ts over a port of fuzzysort 2.0.4's matcher and scoring.

/** [items] whose [keys] fuzzy-match [term], best match first or in their own order when [preserveOrder]. */
fun <T> fuzzyFilter(items: List<T>, term: String, keys: List<(T) -> String?>, preserveOrder: Boolean = false): List<T> {
    if (term.isEmpty()) return items
    val search = PreparedSearch(term)
    val scored = items.mapNotNull { item ->
        keys.mapNotNull { key -> key(item)?.takeIf { it.isNotEmpty() }?.let { fuzzyScore(search, it) } }
            .maxOrNull()
            ?.let { item to it }
    }
    if (preserveOrder) return scored.map { it.first }
    return scored.sortedByDescending { it.second }.map { it.first }
}

/** fuzzysort's score for [term] against [target]: 0 is a perfect match, lower is worse; null when it doesn't match. */
fun fuzzyScore(term: String, target: String): Double? = fuzzyScore(PreparedSearch(term), target)

private class PreparedSearch(term: String) {
    val lower: String = lowerCodes(term.trim())
    val containsSpace = ' ' in lower
    val terms: List<String> = if (containsSpace) lower.split(Regex("\\s+")).filter { it.isNotEmpty() }.distinct() else emptyList()
}

private class Match(val score: Double, val indexes: IntArray)

private fun fuzzyScore(search: PreparedSearch, target: String): Double? {
    val lower = lowerCodes(target)
    val next by lazy { nextBeginningIndexes(target) }
    if (!search.containsSpace) return algorithm(search.lower, target, lower) { next }?.score

    var score = 0.0
    var firstSeenLast = 0
    for (term in search.terms) {
        val match = algorithm(term, target, lower) { next } ?: return null
        score += match.score
        val first = match.indexes[0]
        if (first < firstSeenLast) score -= firstSeenLast - first
        firstSeenLast = first
    }
    val whole = algorithm(search.lower, target, lower) { next }
    return if (whole != null && whole.score > score) whole.score else score
}

/** Lower case one UTF-16 unit at a time, as JavaScript does, so indexes line up with the original. */
private fun lowerCodes(text: String) = String(CharArray(text.length) { text[it].lowercaseChar() })

private fun algorithm(search: String, target: String, lower: String, nextIndexes: () -> IntArray): Match? {
    val searchLen = search.length
    val targetLen = target.length
    if (searchLen == 0 || targetLen == 0) return null

    val simple = IntArray(searchLen)
    var searchI = 0
    var targetI = 0
    while (true) {
        if (search[searchI] == lower[targetI]) {
            simple[searchI] = targetI
            if (++searchI == searchLen) break
        }
        if (++targetI >= targetLen) return null
    }

    val next = nextIndexes()
    val strict = IntArray(searchLen)
    var strictLen = 0
    var successStrict = false
    searchI = 0
    targetI = if (simple[0] == 0) 0 else next[simple[0] - 1]
    var backtrackCount = 0
    if (targetI != targetLen) {
        while (true) {
            if (targetI >= targetLen) {
                if (searchI <= 0) break
                if (++backtrackCount > 200) break
                searchI--
                targetI = next[strict[--strictLen]]
            } else if (search[searchI] == lower[targetI]) {
                strict[strictLen++] = targetI
                if (++searchI == searchLen) {
                    successStrict = true
                    break
                }
                targetI++
            } else {
                targetI = next[targetI]
            }
        }
    }

    val substringIndex = lower.indexOf(search, simple[0])
    val isSubstring = substringIndex != -1
    if (isSubstring && !successStrict) for (i in 0 until searchLen) simple[i] = substringIndex + i
    val isSubstringBeginning = isSubstring && substringIndex > 0 && next[substringIndex - 1] == substringIndex

    val best = if (successStrict) strict else simple
    var score = 0.0
    var extraGroups = 0
    for (i in 1 until searchLen) {
        if (best[i] - best[i - 1] != 1) {
            score -= best[i]
            extraGroups++
        }
    }
    val unmatchedDistance = best[searchLen - 1] - best[0] - (searchLen - 1)
    score -= (12 + unmatchedDistance) * extraGroups
    if (best[0] != 0) score -= best[0] * best[0] * 0.2
    if (!successStrict) {
        score *= 1000
    } else {
        var uniqueBeginnings = 1
        var i = next[0]
        while (i < targetLen) {
            uniqueBeginnings++
            i = next[i]
        }
        if (uniqueBeginnings > 24) score *= (uniqueBeginnings - 24) * 10
    }
    if (isSubstring) score /= 1 + searchLen * searchLen
    if (isSubstringBeginning) score /= 1 + searchLen * searchLen
    score -= targetLen - searchLen
    return Match(score, best.copyOf(searchLen))
}

/** For each index, where the next word begins: a capital after a non-capital, or any non-alphanumeric boundary. */
private fun nextBeginningIndexes(target: String): IntArray {
    val beginnings = mutableListOf<Int>()
    var wasUpper = false
    var wasAlphanum = false
    for ((i, c) in target.withIndex()) {
        val isUpper = c in 'A'..'Z'
        val isAlphanum = isUpper || c in 'a'..'z' || c in '0'..'9'
        if (isUpper && !wasUpper || !wasAlphanum || !isAlphanum) beginnings += i
        wasUpper = isUpper
        wasAlphanum = isAlphanum
    }
    val next = IntArray(target.length)
    var cursor = 0
    var lastBeginning = beginnings.getOrElse(0) { target.length }
    for (i in target.indices) {
        if (lastBeginning <= i) {
            cursor++
            lastBeginning = beginnings.getOrElse(cursor) { target.length }
        }
        next[i] = lastBeginning
    }
    return next
}
