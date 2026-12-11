package app.parchment.lib.identity

object EmailAddress {
    // zod's `.email()` pattern, which the web's sign-in form validates with.
    private val PATTERN = Regex(
        "^(?!\\.)(?!.*\\.\\.)([A-Z0-9_'+\\-.]*)[A-Z0-9_+-]@([A-Z0-9][A-Z0-9\\-]*\\.)+[A-Z]{2,}$",
        RegexOption.IGNORE_CASE,
    )

    fun isValid(text: String): Boolean = PATTERN.matches(text.trim())
}
