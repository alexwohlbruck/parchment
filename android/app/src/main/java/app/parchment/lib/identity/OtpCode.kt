package app.parchment.lib.identity

object OtpCode {
    const val LENGTH = 8

    /** The digits of whatever was typed, pasted or autofilled, up to a full code. */
    fun sanitize(text: String): String = text.filter { it in '0'..'9' }.take(LENGTH)

    fun isComplete(code: String): Boolean = code.length == LENGTH && code.all { it in '0'..'9' }
}
