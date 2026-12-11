package app.parchment.services.platform

import android.content.Context
import android.util.Log
import androidx.appsearch.app.AppSearchSchema
import androidx.appsearch.app.AppSearchSchema.StringPropertyConfig
import androidx.appsearch.app.AppSearchSession
import androidx.appsearch.app.GenericDocument
import androidx.appsearch.app.PutDocumentsRequest
import androidx.appsearch.app.SearchSpec
import androidx.appsearch.app.SetSchemaRequest
import androidx.appsearch.platformstorage.PlatformStorage
import app.parchment.lib.api.ServerPreset
import app.parchment.lib.i18n.Translate
import app.parchment.lib.platform.SystemSearchEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * The Library in the system's search (Pixel Launcher), through AppSearch's platform storage: on this device only, shown
 * to the system UI, replaced whole on each change and emptied on sign-out. Each item links to its page on the web app,
 * which the app's App Links open.
 */
class SystemSearchIndex(private val context: Context, private val t: Translate) {
    private val mutex = Mutex()
    private var session: AppSearchSession? = null
    private var indexed: List<SystemSearchEntry>? = null

    suspend fun replace(entries: List<SystemSearchEntry>) = mutex.withLock {
        if (entries == indexed) return@withLock
        runCatching {
            withContext(Dispatchers.IO) {
                val session = open()
                session.removeAsync("", SearchSpec.Builder().addFilterSchemas(TYPE).build()).get()
                if (entries.isNotEmpty()) session.putAsync(PutDocumentsRequest.Builder().addGenericDocuments(entries.map(::document)).build()).get()
                session.requestFlushAsync().get()
            }
            indexed = entries
        }.onFailure { Log.w(TAG, "Couldn't update system search", it) }
    }

    suspend fun clear() = replace(emptyList())

    private fun open(): AppSearchSession = session ?: PlatformStorage.createSearchSessionAsync(PlatformStorage.SearchContext.Builder(context, DATABASE).build())
        .get()
        .also { created ->
            created.setSchemaAsync(
                SetSchemaRequest.Builder().addSchemas(SCHEMA).setForceOverride(true).setSchemaTypeDisplayedBySystem(TYPE, true).build(),
            ).get()
            session = created
        }

    private fun document(entry: SystemSearchEntry): GenericDocument = GenericDocument.Builder<GenericDocument.Builder<*>>(NAMESPACE, entry.id, TYPE)
        .setPropertyString(NAME, entry.name)
        .setPropertyString(DESCRIPTION, t(entry.kind.labelKey))
        .setPropertyString(URL, ServerPreset.Production.webOrigin + entry.path)
        .build()

    companion object {
        private const val TAG = "SystemSearchIndex"
        private const val DATABASE = "parchment-library"
        private const val NAMESPACE = "library"
        const val TYPE = "ParchmentItem"
        private const val NAME = "name"
        private const val DESCRIPTION = "description"
        private const val URL = "url"

        private fun indexed(name: String) = StringPropertyConfig.Builder(name)
            .setCardinality(AppSearchSchema.PropertyConfig.CARDINALITY_OPTIONAL)
            .setIndexingType(StringPropertyConfig.INDEXING_TYPE_PREFIXES)
            .setTokenizerType(StringPropertyConfig.TOKENIZER_TYPE_PLAIN)
            .build()

        private val SCHEMA = AppSearchSchema.Builder(TYPE)
            .addProperty(indexed(NAME))
            .addProperty(indexed(DESCRIPTION))
            .addProperty(StringPropertyConfig.Builder(URL).setCardinality(AppSearchSchema.PropertyConfig.CARDINALITY_OPTIONAL).build())
            .build()
    }
}
