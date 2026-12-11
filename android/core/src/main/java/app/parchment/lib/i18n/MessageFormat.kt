package app.parchment.lib.i18n

import java.math.BigDecimal
import kotlin.math.abs
import kotlin.math.min

/** vue-i18n 9's message syntax and default plural rule, so a web string formats the same in the app. */
object MessageFormat {
    private const val MAX_LINK_DEPTH = 16

    fun format(
        source: String,
        named: Map<String, Any?> = emptyMap(),
        list: List<Any?> = emptyList(),
        count: Int? = null,
        resolve: (String) -> String? = { null },
    ): String {
        val forms = Parser(source).parse() ?: return source
        val choice = pluralChoice(named, count)
        val args = named.toMutableMap()
        if (count != null) {
            for (key in listOf("count", "n")) if (isFalsy(args[key])) args[key] = choice
        }
        return evaluate(forms, Context(args, list, choice, resolve), 0)
    }

    private sealed interface Node {
        data class Text(val text: String) : Node
        data class Named(val name: String) : Node
        data class ListItem(val index: Int) : Node
        data class Linked(val modifier: String?, val key: Node) : Node
    }

    private class Context(
        val named: Map<String, Any?>,
        val list: List<Any?>,
        val choice: Double,
        val resolve: (String) -> String?,
    )

    private fun evaluate(forms: List<List<Node>>, context: Context, depth: Int): String {
        val form = if (forms.size > 1) {
            val index = pluralIndex(context.choice, forms.size)
            if (index == null || index >= forms.size) return ""
            forms[index]
        } else {
            forms[0]
        }
        return form.joinToString("") { render(it, context, depth) }
    }

    private fun render(node: Node, context: Context, depth: Int): String = when (node) {
        is Node.Text -> node.text
        is Node.Named -> display(context.named[node.name])
        is Node.ListItem -> display(context.list.getOrNull(node.index))
        is Node.Linked -> {
            val raw = context.resolve(render(node.key, context, depth))
            val forms = raw?.let { Parser(it).parse() }
            if (depth >= MAX_LINK_DEPTH || forms == null) "" else applyModifier(node.modifier, evaluate(forms, context, depth + 1))
        }
    }

    private fun applyModifier(modifier: String?, text: String): String = when (modifier) {
        "upper" -> text.uppercase()
        "lower" -> text.lowercase()
        "capitalize" -> text.replaceFirstChar { it.uppercase() }
        else -> text
    }

    private fun pluralChoice(named: Map<String, Any?>, count: Int?): Double =
        number(named["count"]) ?: number(named["n"]) ?: count?.toDouble() ?: -1.0

    private fun pluralIndex(choice: Double, forms: Int): Int? {
        val value = abs(choice)
        if (forms == 2) return if (value == 0.0 || value > 1) 1 else 0
        val index = if (value == 0.0) 0.0 else min(value, 2.0)
        return if (index % 1.0 == 0.0) index.toInt() else null
    }

    private fun number(value: Any?): Double? = (value as? Number)?.toDouble()

    private fun isFalsy(value: Any?): Boolean = when (value) {
        null -> true
        is String -> value.isEmpty()
        is Boolean -> !value
        is Number -> value.toDouble().let { it == 0.0 || it.isNaN() }
        else -> false
    }

    private fun display(value: Any?): String = when (value) {
        null -> ""
        is String -> value
        is Double -> jsNumber(value)
        is Float -> jsNumber(value.toDouble())
        else -> value.toString()
    }

    private fun jsNumber(value: Double): String = when {
        value.isNaN() -> "NaN"
        value.isInfinite() -> if (value < 0) "-Infinity" else "Infinity"
        value == 0.0 -> "0"
        value % 1.0 == 0.0 && abs(value) < 1e21 -> BigDecimal(value).toPlainString()
        else -> value.toString()
    }

    private class Parser(private val source: String) {
        private var i = 0
        private val current: Char? get() = source.getOrNull(i)
        private fun peek(offset: Int): Char? = source.getOrNull(i + offset)

        fun parse(): List<List<Node>>? {
            val forms = mutableListOf<List<Node>>()
            var nodes = mutableListOf<Node>()
            val text = StringBuilder()
            fun flush() {
                if (text.isNotEmpty()) nodes += Node.Text(text.toString())
                text.clear()
            }
            while (true) {
                val ch = current ?: break
                when {
                    ch == '|' -> {
                        while (text.isNotEmpty() && isSpace(text.last())) text.setLength(text.length - 1)
                        flush()
                        forms += nodes
                        nodes = mutableListOf()
                        i++
                        skipSpaces()
                    }
                    ch == '{' -> {
                        flush()
                        nodes += placeholder() ?: return null
                    }
                    ch == '}' -> return null
                    ch == '@' -> {
                        flush()
                        nodes += linked() ?: return null
                    }
                    ch == '%' && peek(1) == '{' -> i++
                    else -> {
                        text.append(ch)
                        i++
                    }
                }
            }
            flush()
            forms += nodes
            return forms
        }

        private fun placeholder(namedOnly: Boolean = false): Node? {
            i++
            skipSpaces()
            val ch = current ?: return null
            val node = when {
                isIdentifierStart(ch) -> Node.Named(take(::isNamedIdentifier))
                namedOnly -> return null
                ch.isAsciiDigit() || (ch == '-' && peek(1)?.isAsciiDigit() == true) -> {
                    val sign = if (ch == '-') -1 else 1
                    if (ch == '-') i++
                    Node.ListItem(sign * (take { it.isAsciiDigit() }.toIntOrNull() ?: 0))
                }
                ch == '\'' -> Node.Text(literal() ?: return null)
                else -> return null
            }
            skipSpaces()
            if (current != '}') return null
            i++
            return node
        }

        private fun literal(): String? {
            i++
            val value = StringBuilder()
            while (true) {
                val ch = current ?: return null
                if (ch == '\'' || ch == '\n') break
                i++
                if (ch != '\\') {
                    value.append(ch)
                    continue
                }
                when (val escape = current) {
                    '\\', '\'' -> {
                        value.append(escape)
                        i++
                    }
                    'u', 'U' -> {
                        val digits = if (escape == 'u') 4 else 6
                        i++
                        val hex = source.substring(i, min(i + digits, source.length))
                        if (hex.length != digits || !hex.all { it.isHexDigit() }) return null
                        val code = hex.toInt(16)
                        if (code in 0xD800..0xDFFF || code > 0x10FFFF) return null
                        value.appendCodePoint(code)
                        i += digits
                    }
                    else -> return null
                }
            }
            if (current != '\'') return null
            i++
            return value.toString()
        }

        private fun linked(): Node? {
            i++
            var modifier: String? = null
            if (current == '.') {
                i++
                if (current?.let(::isIdentifierStart) != true) return null
                modifier = take(::isIdentifier)
            }
            if (current != ':') return null
            i++
            if (current == '{') return Node.Linked(modifier, placeholder(namedOnly = true) ?: return null)
            if (current == null || current == '.' || current == ':') return null
            val key = take { it !in "{%@|() " }
            return if (key.isEmpty()) null else Node.Linked(modifier, Node.Text(key))
        }

        private fun take(predicate: (Char) -> Boolean): String {
            val start = i
            while (current?.let(predicate) == true) i++
            return source.substring(start, i)
        }

        private fun skipSpaces() {
            while (current?.let(::isSpace) == true) i++
        }
    }

    private fun isSpace(ch: Char) = ch == ' ' || ch == '\n'
    private fun Char.isAsciiDigit() = this in '0'..'9'
    private fun Char.isHexDigit() = this in '0'..'9' || this in 'a'..'f' || this in 'A'..'F'
    private fun isIdentifierStart(ch: Char) = ch in 'a'..'z' || ch in 'A'..'Z' || ch == '_'
    private fun isIdentifier(ch: Char) = isIdentifierStart(ch) || ch.isAsciiDigit() || ch == '$'
    private fun isNamedIdentifier(ch: Char) = isIdentifier(ch) || ch == '-'
}
