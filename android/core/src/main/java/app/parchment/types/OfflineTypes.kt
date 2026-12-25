package app.parchment.types

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.DoubleArraySerializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

// Mirrors web/src/types/offline.types.ts, with the server and packs 21's data model adds.

/** `[west, south, east, north]` in degrees, encoded as the web's array. */
@Serializable(with = OfflineBoundsSerializer::class)
data class OfflineBounds(val west: Double, val south: Double, val east: Double, val north: Double) {
    val center: Coordinates get() = Coordinates((south + north) / 2, (west + east) / 2)

    operator fun contains(point: Coordinates) = point.lng in west..east && point.lat in south..north

    fun toGeometryBounds() = GeometryBounds(minLat = south, minLng = west, maxLat = north, maxLng = east)

    companion object {
        fun around(points: List<Coordinates>): OfflineBounds? {
            if (points.isEmpty()) return null
            return OfflineBounds(points.minOf { it.lng }, points.minOf { it.lat }, points.maxOf { it.lng }, points.maxOf { it.lat })
        }
    }
}

object OfflineBoundsSerializer : KSerializer<OfflineBounds> {
    private val array = DoubleArraySerializer()
    override val descriptor: SerialDescriptor = array.descriptor

    override fun serialize(encoder: Encoder, value: OfflineBounds) =
        encoder.encodeSerializableValue(array, doubleArrayOf(value.west, value.south, value.east, value.north))

    override fun deserialize(decoder: Decoder): OfflineBounds {
        val values = decoder.decodeSerializableValue(array)
        return OfflineBounds(values[0], values[1], values[2], values[3])
    }
}

@Serializable
enum class OfflineSourceKind(val id: String) {
    @SerialName("vector") Vector("vector"),
    @SerialName("raster") Raster("raster"),
    @SerialName("raster-dem") RasterDem("raster-dem"),
    ;

    companion object {
        fun parse(id: String?) = entries.firstOrNull { it.id == id }
    }
}

/** One tile pyramid an area can save. [styleMaxzoom] is the runtime source's own, kept in the region style. */
data class OfflineSource(
    val kind: OfflineSourceKind,
    val tiles: List<String>,
    val minzoom: Int,
    val maxzoom: Int,
    val bounds: OfflineBounds? = null,
    val files: List<String> = emptyList(),
    val styleMaxzoom: Int? = null,
    val tileSize: Int? = null,
    val encoding: String? = null,
)

/** Something Save an area offers: the map itself, 3D terrain, or a layer. [files] count toward the plan as the web counts them. */
data class OfflineLayerOption(
    val id: String,
    val name: String,
    val icon: String?,
    val sources: List<OfflineSource>,
    val files: List<String>,
    val required: Boolean = false,
)

@Serializable
enum class OfflinePackageKind {
    @SerialName("places") Places,
    @SerialName("timetable") Timetable,
    @SerialName("streets") Streets,
    ;

    val id: String get() = name.lowercase()
}

@Serializable
data class OfflinePackageRef(val kind: OfflinePackageKind, val url: String)

@Serializable
enum class OfflineRegionStatus {
    @SerialName("downloading") Downloading,
    @SerialName("paused") Paused,
    @SerialName("ready") Ready,
    @SerialName("failed") Failed,
}

/** A pack of the area's tiles, split by the zoom its sources stop at. */
@Serializable
enum class OfflinePart(val minZoom: Double, val maxZoom: Double) {
    @SerialName("tiles") Tiles(0.0, 16.0),
    @SerialName("terrain") Terrain(0.0, 12.0),
    @SerialName("raster") Raster(0.0, 15.0),
    ;

    val id: String get() = name.lowercase()

    companion object {
        fun parse(id: String) = entries.firstOrNull { it.id == id }
    }
}

/** A saved area (`OfflineRegion`), with the server it belongs to and the packs it has. */
@Serializable
data class OfflineRegion(
    val id: String,
    val server: String,
    val name: String,
    val bounds: OfflineBounds,
    val layers: List<LayerRef>,
    val parts: List<OfflinePart>,
    val packages: List<OfflinePackageRef>? = null,
    val timetableUntil: String? = null,
    val timetableSavedAt: String? = null,
    val keepUntil: String? = null,
    val status: OfflineRegionStatus,
    val total: Int,
    val saved: Int,
    val failed: Int,
    val bytes: Long,
    val estimatedBytes: Long? = null,
    val createdAt: String,
    val updatedAt: String,
) {
    @Serializable
    data class LayerRef(val id: String, val name: String)

    val packageKinds: Set<OfflinePackageKind> get() = packages.orEmpty().map { it.kind }.toSet()
}
