package app.parchment.lib.storage

import java.security.MessageDigest

/** A server as account ids and per-server caches key it: trimmed, without its trailing `/`, lowercased. */
fun normalizeServer(server: String): String = server.trim().removeSuffix("/").lowercase()

/** The first 32 hex characters of SHA-256 over `<server>|<userId>`. */
fun accountId(server: String, userId: String): String =
    MessageDigest.getInstance("SHA-256")
        .digest("${normalizeServer(server)}|$userId".encodeToByteArray())
        .joinToString("") { "%02x".format(it) }
        .take(32)
