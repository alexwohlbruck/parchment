package app.parchment.lib.library

import app.parchment.types.Collection
import app.parchment.types.CollectionRole

// The web's lib/library/collection-access.ts.

/** Owners and editors can change what is in a collection; viewers only read. */
fun canWriteCollection(collection: Collection): Boolean =
    collection.role.isNullOrEmpty() || collection.role == CollectionRole.OWNER || collection.role == CollectionRole.EDITOR
