package app.parchment.lib.library

import app.parchment.types.Collection
import app.parchment.types.CollectionScheme

// The web's lib/library/collection-persistence.ts.

/** A collection as it may be written to disk: a private one keeps only its sealed envelope, never its decrypted look. */
fun persistableCollection(collection: Collection): Collection {
    if (collection.scheme != CollectionScheme.USER_E2EE) return collection
    return collection.copy(name = null, description = null, icon = null, iconPack = null, iconColor = null)
}
