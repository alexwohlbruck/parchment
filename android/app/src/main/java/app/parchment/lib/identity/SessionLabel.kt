package app.parchment.lib.identity

/** The OS and client a session signed in from, named as ua-parser-js 1.0 names them on the web. */
data class SessionDevice(val os: String?, val client: String?) {
    /** `"<os> · <client>"`, or null for the UI's "Unknown device". */
    val label: String? get() = listOfNotNull(os, client).joinToString(" · ").ifEmpty { null }
}

private fun rule(pattern: String, name: String) = Regex(pattern, RegexOption.IGNORE_CASE) to name

private val nativeApp = Regex("""^Parchment/\S+ \((iOS|Android)[ ;]""")

private val osRules = listOf(
    rule("""windows[/ ]([ntce\d. ]+\w)(?!.+xbox)""", "Windows"),
    rule("""[adehimnop]{4,7}\b(?:.*os (\w+) like mac|; opera)""", "iOS"),
    rule("""mac os x|macintosh""", "Mac OS"),
    rule("""\bandroid""", "Android"),
    rule("""\bcros [\w]+(?:\)| [\w.]+\b)""", "Chromium OS"),
    rule("""\bubuntu""", "Ubuntu"),
    rule("""\blinux""", "Linux"),
)

private val clientRules = listOf(
    rule("""\b(?:crmo|crios)/[\w.]+""", "Chrome"),
    rule("""edg(?:e|ios|a)?/[\w.]+""", "Edge"),
    rule("""\bopr/[\w.]+""", "Opera"),
    rule("""fxios/[\w.-]+""", "Firefox"),
    rule("""samsungbrowser/[\w.]+""", "Samsung Internet"),
    rule(""" wv\).+chrome/[\w.]+""", "Chrome WebView"),
    rule("""droid.+ version/[\w.]+\b.+(?:mobile safari|safari)""", "Android Browser"),
    rule("""\bchrome/v?[\w.]+""", "Chrome"),
    rule("""version/[\w.,]+ .*mobile/\w+ safari""", "Mobile Safari"),
    rule("""version/[\w.,]+ .*safari""", "Safari"),
    rule("""firefox/[\w.]+""", "Firefox"),
)

private fun List<Pair<Regex, String>>.match(ua: String) = firstOrNull { it.first.containsMatchIn(ua) }?.second

fun sessionDevice(userAgent: String?): SessionDevice {
    if (userAgent.isNullOrEmpty()) return SessionDevice(null, null)
    nativeApp.find(userAgent)?.let { return SessionDevice(it.groupValues[1], "Parchment") }
    return SessionDevice(osRules.match(userAgent), clientRules.match(userAgent))
}
