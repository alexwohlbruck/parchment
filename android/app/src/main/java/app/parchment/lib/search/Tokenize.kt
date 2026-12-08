package app.parchment.lib.search

import java.text.Normalizer

private val DIACRITICS = Regex("\\p{M}+")
private val SEPARATORS = Regex("[^\\p{L}\\p{N}]+")

/** Port of `tokenize.ts`: lower-case words with accents stripped, for matching typed text. */
fun tokenize(text: String): List<String> =
    Normalizer.normalize(text, Normalizer.Form.NFD).replace(DIACRITICS, "").lowercase().split(SEPARATORS).filter { it.isNotEmpty() }

fun everyTokenPrefixes(tokens: List<String>, words: List<String>) = tokens.all { token -> words.any { it.startsWith(token) } }
