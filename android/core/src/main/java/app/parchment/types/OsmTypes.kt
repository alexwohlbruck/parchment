package app.parchment.types

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** The server's `OsmNote` (`types/osm-note.types.ts`). */
@Serializable
data class OsmNote(
    val id: Long,
    val lat: Double,
    val lng: Double,
    val status: String,
    val comments: List<OsmNoteComment> = emptyList(),
    val createdAt: String,
    val closedAt: String? = null,
) {
    val isOpen: Boolean get() = status == "open"
}

@Serializable
data class OsmNoteComment(
    val date: String,
    val uid: Long? = null,
    val user: String? = null,
    val action: String? = null,
    val text: String? = null,
) {
    /** A resolve or reactivate with no words reads as a caption in the thread. */
    val isBareAction: Boolean get() = (action == "closed" || action == "reopened") && text.isNullOrEmpty()

    /** OSM's `2026-12-08 16:30:18 UTC`, as epoch millis. */
    val epochMillis: Long? get() = parseOsmDate(date)

    companion object {
        private val format = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss 'UTC'")

        fun parseOsmDate(text: String): Long? =
            runCatching { LocalDateTime.parse(text, format).toInstant(ZoneOffset.UTC).toEpochMilli() }.getOrNull()
    }
}

/** The tagging schema's field, as `GET /osm/presets/:id` sends it. */
@Serializable
data class FieldDefinition(
    val id: String,
    val key: String = id,
    val keys: List<String>? = null,
    val type: String = "text",
    val label: String = id,
    val placeholder: String? = null,
    /** In the server's order: a JSON object keeps it. */
    val options: JsonObject? = null,
    val primary: Boolean? = true,
) {
    data class Option(val value: String, val label: String)

    val optionList: List<Option>
        get() = options.orEmpty().mapNotNull { (value, label) -> labelOf(label)?.let { Option(value, it) } }

    private fun labelOf(label: JsonElement): String? =
        (label as? JsonPrimitive)?.contentOrNull ?: (label as? JsonObject)?.get("title")?.jsonPrimitive?.contentOrNull
}

/** A preset in the picker, with the app's resolved POI icon (`PresetSummary`). */
@Serializable
data class PresetSummary(
    val id: String,
    val name: String = "",
    val iconName: String? = null,
    val iconPack: String? = null,
    val iconCategory: String? = null,
    val tags: Map<String, String> = emptyMap(),
    val addTags: Map<String, String>? = null,
)

@Serializable
data class EditablePreset(
    val id: String,
    val name: String,
    val iconName: String? = null,
    val iconPack: String? = null,
    val iconCategory: String? = null,
    val tags: Map<String, String> = emptyMap(),
    val addTags: Map<String, String>? = null,
    val fields: List<FieldDefinition> = emptyList(),
) {
    val summary: PresetSummary get() = PresetSummary(id, name, iconName, iconPack, iconCategory, tags, addTags)
}

@Serializable
data class NsiBrand(
    val id: String,
    val name: String,
    val tags: Map<String, String> = emptyMap(),
    val wikidata: String? = null,
    val logoUrl: String? = null,
)

@Serializable
data class BrandChoice(val brand: NsiBrand, val preset: PresetSummary)

@Serializable
data class PresetSearchResults(val results: List<PresetSummary> = emptyList(), val brands: List<BrandChoice> = emptyList())

/** `OsmLiveElement`: the element as OpenStreetMap has it now. */
@Serializable
data class OsmLiveElement(
    val type: String,
    val id: Long,
    val version: Int,
    val lat: Double? = null,
    val lon: Double? = null,
    val tags: Map<String, String> = emptyMap(),
)

@Serializable
data class OsmElementResponse(val element: OsmLiveElement, val preset: EditablePreset? = null)

@Serializable
data class DuplicateCandidate(
    val osm: String,
    val name: String? = null,
    val placeType: String? = null,
    val lat: Double,
    val lng: Double,
    val distanceM: Double,
)

@Serializable
data class OsmServerConfig(val server: String, val serverUrl: String) {
    /** The host to name in the sandbox notice; null on production. */
    val sandboxHost: String? get() = if (server == "production") null else serverUrl.replace(Regex("^https?://"), "")
}

@Serializable
data class SubmitEditElement(
    val type: String,
    val id: Long? = null,
    val version: Int? = null,
    val lat: Double? = null,
    val lon: Double? = null,
    val tags: Map<String, String>,
)

/** `SubmitEditInput`. */
@Serializable
data class SubmitEditInput(val comment: String, val action: String, val element: SubmitEditElement, val webPlaceId: String? = null)

@Serializable
data class SubmitEditResult(val changesetId: Long, val osmType: String, val osmId: Long, val version: Int)

/** A pending quick edit; only its tags are read. */
@Serializable
data class OsmEdit(val tags: Map<String, String> = emptyMap())

@Serializable
data class TagChange(val key: String, val from: String? = null, val to: String? = null)

/** Suggested updates to a feature's tags, and the chain they come from. */
@Serializable
data class TagUpgrade(val changes: List<TagChange> = emptyList(), val brand: NsiBrand? = null)
