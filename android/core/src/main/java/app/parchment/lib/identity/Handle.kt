package app.parchment.lib.identity

// The web's lib/identity/handle.ts and the server's lib/federation/handle.ts.

object Handle {
    private val ALIAS = Regex("^[a-zA-Z0-9_]{3,30}$")

    fun isValidAlias(alias: String) = ALIAS.matches(alias)

    /** Aliases are looked up case-insensitively, so two sides may spell one handle differently. */
    fun canonical(handle: String): String = handle.lowercase()

    fun same(a: String, b: String) = canonical(a) == canonical(b)

    fun domain(handle: String): String = handle.lastIndexOf('@').let { if (it == -1) "" else handle.substring(it + 1).lowercase() }

    fun alias(handle: String): String = handle.substringBefore('@')

    fun isRemote(handle: String, ourDomain: String): Boolean {
        val domain = domain(handle)
        return domain.isNotEmpty() && ourDomain.isNotEmpty() && domain != ourDomain.lowercase()
    }
}
