package app.parchment.lib.command

import java.text.Normalizer

/**
 * The web's `fuzzyFilter` (fuzzysort over `name`, `description` and `keywords`): every word of [term] must match one of
 * [keys], as a prefix, a substring or letters in order; items come back best first, ties in their given order. An empty
 * term keeps every item as it was.
 */
fun <T> fuzzyFilter(items: List<T>, term: String, keys: (T) -> List<String?>): List<T> {
    val words = fold(term).split(WHITESPACE).filter { it.isNotEmpty() }
    if (words.isEmpty()) return items
    return items
        .mapIndexedNotNull { index, item ->
            val targets = keys(item).map { it?.let(::fold).orEmpty() }
            var total = 0
            for (word in words) {
                total += targets.mapIndexedNotNull { keyIndex, target -> fuzzyScore(word, target)?.minus(keyIndex * KEY_STEP) }.maxOrNull()
                    ?: return@mapIndexedNotNull null
            }
            Triple(item, total, index)
        }
        .sortedWith(compareByDescending<Triple<T, Int, Int>> { it.second }.thenBy { it.third })
        .map { it.first }
}

/**
 * How well [word] matches [target], both folded, or null when it doesn't: whole, prefix, word start, substring, then
 * letters in order. Letters in order match within one word of the target, so a short query can't find itself spread
 * across a sentence.
 */
internal fun fuzzyScore(word: String, target: String): Int? {
    if (word.isEmpty()) return 0
    if (target.isEmpty()) return null
    return when {
        target == word -> 100
        target.startsWith(word) -> 90
        WORD_START.findAll(target).any { target.startsWith(word, it.range.first) } -> 80
        target.contains(word) -> 60
        else -> target.split(WORD_BREAK).mapNotNull { subsequenceScore(word, it) }.maxOrNull()
    }
}

/** Letters of [word] in order within [target], one word: 40 from its first letter, 20 later, less a point per gap. */
private fun subsequenceScore(word: String, target: String): Int? {
    var best: Int? = null
    var start = target.indexOf(word[0])
    while (start >= 0) {
        var at = start
        var matched = 1
        while (matched < word.length) {
            at = target.indexOf(word[matched], at + 1)
            if (at < 0) break
            matched++
        }
        if (matched < word.length) break
        val score = (if (start == 0) 40 else 20) - (at - start + 1 - word.length)
        if (best == null || score > best) best = score
        start = target.indexOf(word[0], start + 1)
    }
    return best
}

private fun fold(text: String) = Normalizer.normalize(text, Normalizer.Form.NFD).replace(COMBINING_MARKS, "").lowercase()

private const val KEY_STEP = 2
private val WHITESPACE = Regex("\\s+")
private val WORD_BREAK = Regex("[^\\p{L}\\p{N}]+")
private val WORD_START = Regex("(?<![\\p{L}\\p{N}])[\\p{L}\\p{N}]")
private val COMBINING_MARKS = Regex("\\p{Mn}+")
