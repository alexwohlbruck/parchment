package app.parchment.lib.identity

import java.security.MessageDigest

// The web's lib/identity/recovery-words.ts: BIP-39 over the 32-byte seed.

class RecoveryWordsException(val problem: Problem, val word: String? = null) :
    IllegalArgumentException("Invalid recovery words: $problem") {
    enum class Problem { OldKey, UnknownWord, WordCount, Checksum }
}

/** [wordList] is the 2,048-word English list, `assets/bip39-english.txt`. */
class RecoveryWords(private val wordList: List<String>) {
    private val indexOf = wordList.withIndex().associate { (i, word) -> word to i }

    init {
        require(wordList.size == 2048) { "BIP-39 needs 2048 words, got ${wordList.size}" }
    }

    fun fromSeed(seed: ByteArray): List<String> {
        require(seed.size == SEED_BYTES) { "Seed must be $SEED_BYTES bytes" }
        val bits = seed + checksum(seed)
        return List(WORD_COUNT) { wordList[readBits(bits, it * 11)] }
    }

    /** Throws [RecoveryWordsException] naming the first problem, in the web's order. */
    fun parse(input: String): ByteArray {
        if (OLD_KEY.matches(input.replace(WHITESPACE, ""))) throw RecoveryWordsException(RecoveryWordsException.Problem.OldKey)
        val words = input.lowercase().split(NON_LETTERS).filter { it.isNotEmpty() }
        words.firstOrNull { it !in indexOf }?.let { throw RecoveryWordsException(RecoveryWordsException.Problem.UnknownWord, it) }
        if (words.size != WORD_COUNT) throw RecoveryWordsException(RecoveryWordsException.Problem.WordCount)
        val bits = ByteArray(SEED_BYTES + 1)
        words.forEachIndexed { i, word -> writeBits(bits, i * 11, indexOf.getValue(word)) }
        val seed = bits.copyOf(SEED_BYTES)
        if (bits[SEED_BYTES] != checksum(seed)) throw RecoveryWordsException(RecoveryWordsException.Problem.Checksum)
        return seed
    }

    companion object {
        const val WORD_COUNT = 24
        private const val SEED_BYTES = 32
        private val OLD_KEY = Regex("^[A-Za-z0-9+/]{43}=$")
        private val WHITESPACE = Regex("[\\s\\u00A0\\u1680\\u2000-\\u200A\\u2028\\u2029\\u202F\\u205F\\u3000\\uFEFF]+")
        private val NON_LETTERS = Regex("[^a-z]+")

        fun sameWord(typed: String, word: String) = typed.trim().lowercase() == word

        fun pickCheckPosition(random: kotlin.random.Random = kotlin.random.Random.Default) = random.nextInt(WORD_COUNT)

        private fun checksum(seed: ByteArray): Byte = MessageDigest.getInstance("SHA-256").digest(seed)[0]

        private fun readBits(bytes: ByteArray, offset: Int): Int =
            (0 until 11).fold(0) { acc, i -> (acc shl 1) or bit(bytes, offset + i) }

        private fun bit(bytes: ByteArray, index: Int) = (bytes[index / 8].toInt() shr (7 - index % 8)) and 1

        private fun writeBits(bytes: ByteArray, offset: Int, value: Int) {
            for (i in 0 until 11) {
                if ((value shr (10 - i)) and 1 == 1) {
                    val index = offset + i
                    bytes[index / 8] = (bytes[index / 8].toInt() or (1 shl (7 - index % 8))).toByte()
                }
            }
        }
    }
}
