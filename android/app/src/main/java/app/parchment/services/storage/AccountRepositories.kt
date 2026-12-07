package app.parchment.services.storage

/** Vault-sealed values in the `sealed` table. One that won't open is deleted and reads as missing. */
class SealedRepository(private val dao: SealedDao, private val vault: LocalVault, private val clock: () -> Long = System::currentTimeMillis) {
    suspend fun get(key: String): ByteArray? {
        val entry = dao.get(key) ?: return null
        return vault.open(TABLE, key, entry.envelope) ?: run {
            dao.remove(key)
            null
        }
    }

    suspend fun put(key: String, plaintext: ByteArray) = dao.put(SealedEntry(key, vault.seal(TABLE, key, plaintext), clock()))

    suspend fun remove(key: String) = dao.remove(key)

    private companion object {
        const val TABLE = "sealed"
    }
}

/** Single-document caches in the `documents` table, such as `layers:default-state`. */
class DocumentRepository(private val dao: DocumentsDao, private val clock: () -> Long = System::currentTimeMillis) {
    suspend fun get(key: String): String? = dao.get(key)?.row

    suspend fun put(key: String, row: String) = dao.put(DocumentEntry(key, row, clock()))

    suspend fun remove(key: String) = dao.remove(key)
}
