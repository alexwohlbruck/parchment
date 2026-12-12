package app.parchment.types

import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.serialization.json.JsonObject

// Mirror server/src/schema/canvases.schema.ts and the web's types/canvas.types.ts.

/**
 * A canvas row. A shareable canvas carries its display fields and [body] in plain text; a private one carries only
 * envelopes, which [hydrateCanvas][app.parchment.lib.library.hydrateCanvas] opens into the same fields.
 */
@Serializable
data class SavedCanvas(
    val id: String,
    val userId: String = "",
    val scheme: String = CollectionScheme.SERVER_KEY,
    val isPublic: Boolean = false,
    val publicToken: String? = null,
    val name: String? = null,
    val description: String? = null,
    val icon: String? = null,
    val iconColor: String? = null,
    val body: JsonObject? = null,
    val metadataEncrypted: String? = null,
    val metadataKeyVersion: Int = 1,
    val bodyEncrypted: String? = null,
    val archivedAt: String? = null,
    val createdAt: String = "",
    val updatedAt: String = "",
    /** The envelopes wouldn't open on this device. */
    @Transient val undecryptable: Boolean = false,
) {
    val isPrivate: Boolean get() = scheme == CollectionScheme.USER_E2EE
}
