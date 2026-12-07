package app.parchment.lib.library

import app.parchment.types.Collection

// The web's lib/library/display-metadata.ts.

data class DisplayMetadata(
    val name: String? = null,
    val description: String? = null,
    val icon: String? = null,
    val iconPack: String? = null,
    val iconColor: String? = null,
)

/** [collection] with the decrypted display fields that are present copied on. */
fun stampMetadata(collection: Collection, metadata: DisplayMetadata): Collection = collection.copy(
    name = metadata.name ?: collection.name,
    description = metadata.description ?: collection.description,
    icon = metadata.icon ?: collection.icon,
    iconPack = metadata.iconPack ?: collection.iconPack,
    iconColor = metadata.iconColor ?: collection.iconColor,
)
