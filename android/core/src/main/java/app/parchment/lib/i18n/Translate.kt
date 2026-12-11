package app.parchment.lib.i18n

/** The web's `t()` for a key held as data, as ported web logic calls it. */
fun interface Translate {
    fun translate(key: String, args: Map<String, String>, count: Int?): String

    operator fun invoke(key: String, args: Map<String, String> = emptyMap()): String = translate(key, args, null)

    fun plural(key: String, count: Number, args: Map<String, String> = emptyMap()): String = translate(key, args, count.toInt())
}
