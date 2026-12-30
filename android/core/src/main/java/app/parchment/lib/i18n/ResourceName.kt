package app.parchment.lib.i18n

private val invalidNameChars = Regex("[^A-Za-z0-9_]")

/** The generated resource name for a web key, as scripts/export-native-strings.ts writes it. */
fun resourceName(key: String): String = key.replace(".", "__").replace(invalidNameChars, "_")
