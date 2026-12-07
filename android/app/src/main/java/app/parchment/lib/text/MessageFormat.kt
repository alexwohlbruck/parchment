package app.parchment.lib.text

// vue-i18n's message rules, as 00b specifies: `{name}` and `{0}`, `a | b` and `a | b | c` by count, `{n}`/`{count}`.

/** Picks the plural choice for [count] (2 choices: 1 → first; 3 choices: 0, 1, many), then fills the placeholders. */
fun formatMessage(template: String, args: Map<String, Any?> = emptyMap(), count: Int? = null): String {
    val choices = template.split(" | ")
    val chosen = when {
        count == null || choices.size == 1 -> choices[0]
        choices.size == 2 -> if (count == 1) choices[0] else choices[1]
        else -> choices[minOf(count, 2).coerceAtLeast(0)]
    }
    val values = if (count == null) args else mapOf("n" to count, "count" to count) + args
    return PLACEHOLDER.replace(chosen) { match -> values[match.groupValues[1]]?.toString() ?: match.value }
}

private val PLACEHOLDER = Regex("""\{\s*(\w+)\s*\}""")
