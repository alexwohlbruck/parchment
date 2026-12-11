package app.parchment.lib.libraryimport

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

// The web's lib/library/import/import.types.ts and the server's `library-import.types.ts`.

/** One saved place as another app exported it. A [pin] is a dropped pin: a spot on the map rather than a place. */
data class ImportEntry(
    val key: String,
    val name: String,
    val lat: Double? = null,
    val lng: Double? = null,
    val address: String? = null,
    /** Google's customer id for the place, the decimal `cid` in its Maps links. */
    val googleCid: String? = null,
    val note: String? = null,
    val pin: Boolean = false,
) {
    /** The `ImportCandidate` the server resolves. */
    fun candidate(): JsonObject = JsonObject(
        buildMap {
            put("key", JsonPrimitive(key))
            put("name", JsonPrimitive(name))
            lat?.let { put("lat", JsonPrimitive(it)) }
            lng?.let { put("lng", JsonPrimitive(it)) }
            address?.let { put("address", JsonPrimitive(it)) }
            googleCid?.let { put("googleCid", JsonPrimitive(it)) }
        },
    )
}

/** A list from another app, which becomes one collection. Starred places have no list name of their own. */
data class ImportList(val key: String, val name: String, val kind: Kind, val entries: List<ImportEntry>) {
    enum class Kind { List, Starred, Guide }
}

/** A place the other app keeps as Home, Work or a custom label, which becomes a frequent. */
data class LabeledEntry(val entry: ImportEntry, val label: Label) {
    enum class Label(val id: String) { Home("home"), Work("work"), Custom("custom") }

    val name: String get() = entry.name
}

data class ImportSource(val lists: List<ImportList> = emptyList(), val labeled: List<LabeledEntry> = emptyList()) {
    val isEmpty: Boolean get() = lists.isEmpty() && labeled.isEmpty()
}

/**
 * matched: an OSM place at the spot the other app gave. located: that spot, with nothing on OSM there. guessed: an OSM
 * place with the same name near the rest of the list, for an entry that came with no location at all.
 */
enum class ImportStatus(val id: String) {
    Matched("matched"), Located("located"), Guessed("guessed"), Missing("missing");

    companion object {
        fun of(id: String?) = entries.firstOrNull { it.id == id } ?: Missing
    }
}

private fun JsonElement?.text(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.content
private fun JsonElement?.number(): Double? = (this as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull

data class ImportedPlace(
    val externalIds: Map<String, String>,
    val name: String,
    val address: String? = null,
    val lat: Double,
    val lng: Double,
    val icon: String? = null,
    val iconPack: String? = null,
    val category: String? = null,
) {
    companion object {
        fun from(json: JsonElement?): ImportedPlace? {
            val place = json as? JsonObject ?: return null
            return ImportedPlace(
                externalIds = (place["externalIds"] as? JsonObject).orEmpty().mapNotNull { (k, v) -> v.text()?.let { k to it } }.toMap(),
                name = place["name"].text() ?: "",
                address = place["address"].text(),
                lat = place["lat"].number() ?: return null,
                lng = place["lng"].number() ?: return null,
                icon = place["icon"].text(),
                iconPack = place["iconPack"].text(),
                category = place["category"].text(),
            )
        }
    }
}

data class ResolvedCandidate(val key: String, val status: ImportStatus, val place: ImportedPlace?) {
    companion object {
        fun from(json: JsonElement): ResolvedCandidate? {
            val row = json as? JsonObject ?: return null
            return ResolvedCandidate(row["key"].text() ?: return null, ImportStatus.of(row["status"].text()), ImportedPlace.from(row["place"]))
        }
    }
}
