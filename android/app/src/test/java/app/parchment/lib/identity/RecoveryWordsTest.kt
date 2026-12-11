package app.parchment.lib.identity

import app.parchment.lib.identity.RecoveryWordsException.Problem
import app.parchment.lib.identity.VectorsTest.Companion.hex
import app.parchment.lib.identity.VectorsTest.Companion.recoveryWords
import app.parchment.lib.identity.VectorsTest.Companion.unhex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class RecoveryWordsTest {
    private val seed = "000102030405060708090a0b0c0d0e0f101112131415161718191a1b1c1d1e1f".unhex()
    private val words = recoveryWords.fromSeed(seed)

    private fun problem(input: String) = assertThrows(RecoveryWordsException::class.java) { recoveryWords.parse(input) }

    @Test
    fun pastedWithNumbersAndLineBreaksRestores() {
        val pasted = words.mapIndexed { i, word -> "${i + 1}. ${word.uppercase()}" }.chunked(4).joinToString("\n") { it.joinToString(", ") }
        assertEquals(seed.hex(), recoveryWords.parse(pasted).hex())
    }

    @Test
    fun oldBase64KeyIsNamed() {
        assertEquals(Problem.OldKey, problem(Base64Text.encode(seed).chunked(11).joinToString(" ")).problem)
    }

    @Test
    fun firstUnknownWordIsNamed() {
        val error = problem((words.take(5) + "parchmentt" + "zzzz" + words.drop(7)).joinToString(" "))
        assertEquals(Problem.UnknownWord, error.problem)
        assertEquals("parchmentt", error.word)
    }

    @Test
    fun wrongCountIsWordCount() {
        assertEquals(Problem.WordCount, problem(words.dropLast(1).joinToString(" ")).problem)
        assertEquals(Problem.WordCount, problem((words + words.first()).joinToString(" ")).problem)
    }

    @Test
    fun swappedWordsFailTheChecksum() {
        val swapped = words.toMutableList().apply { add(0, removeAt(1)) }
        assertEquals(Problem.Checksum, problem(swapped.joinToString(" ")).problem)
    }

    @Test
    fun checkWordIgnoresCaseAndSpace() {
        assertEquals(true, RecoveryWords.sameWord("  Amount ", "amount"))
        assertEquals(false, RecoveryWords.sameWord("amount", "abandon"))
    }
}
