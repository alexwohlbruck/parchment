package app.parchment.lib.mapstyle

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** The schema this app reads; a manifest with any other is ignored. */
const val STYLE_MANIFEST_SCHEMA = 1

/** `styles/v1/manifest.json`: which content-hashed file holds each style, sprite and data file. */
@Serializable
data class StyleManifest(
    val schema: Int,
    val commit: String = "",
    /** Each map style's proper name, which isn't translated. */
    val styleNames: Map<String, String> = emptyMap(),
    val styles: Map<String, String>,
    val sprites: Map<String, String>,
    val files: Map<String, String>,
) {
    fun styleFile(variant: MapStyleVariant): String? = styles[variant.key]

    val layerGroupsFile: String? get() = files["layer-groups.json"]

    val controlsFile: String? get() = files["controls.json"]

    val overlaysFile: String? get() = files["overlays.json"]

    /** Every file a variant needs to render, or null when the manifest lacks one. */
    fun filesFor(variant: MapStyleVariant): List<String>? {
        val style = styleFile(variant) ?: return null
        val sprite = sprites[variant.spriteKey] ?: return null
        val globe = files["globe.pmtiles"] ?: return null
        val layerGroups = layerGroupsFile ?: return null
        val controls = controlsFile ?: return null
        val overlays = overlaysFile ?: return null
        return listOf(style, globe, layerGroups, controls, overlays) + spriteFiles(sprite)
    }

    /** Every file the manifest names, across all variants. */
    val allFiles: Set<String>
        get() = styles.values.toSet() + files.values +
            sprites.values.flatMap(::spriteFiles)

    companion object {
        private val json = Json { ignoreUnknownKeys = true }
        private val FILE_NAME = Regex("[A-Za-z0-9._@-]+")

        /** The engine appends the ratio and extension to the style's sprite base name itself. */
        private fun spriteFiles(base: String) =
            listOf("", "@2x").flatMap { ratio -> listOf("$base$ratio.json", "$base$ratio.png") }

        /**
         * Null for anything that isn't a manifest this app supports, such as a web page served in
         * its place, or one naming a file outside the styles folder.
         */
        fun parse(text: String): StyleManifest? =
            runCatching { json.decodeFromString<StyleManifest>(text) }.getOrNull()
                ?.takeIf { it.schema == STYLE_MANIFEST_SCHEMA }
                ?.takeIf { manifest -> manifest.allFiles.all { FILE_NAME.matches(it) && it != "." && it != ".." } }
    }
}
