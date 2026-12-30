package app.parchment.lib.guidance

import app.parchment.lib.directions.canonicalMode
import kotlinx.serialization.Serializable

/**
 * The categories offered for searching ahead (`GET /search/along-route/categories`), in display order for each way
 * of travelling. Each is a regular search category, a preset or a group such as `group/food`.
 */
@Serializable
data class AlongRouteCategories(
    val driving: List<AlongRouteCategory> = emptyList(),
    val cycling: List<AlongRouteCategory> = emptyList(),
    val walking: List<AlongRouteCategory> = emptyList(),
) {
    fun categoriesFor(mode: String): List<AlongRouteCategory> = when (canonicalMode(mode)) {
        "cycling" -> cycling
        "walking" -> walking
        else -> driving
    }
}

/** One option, with the server's short chip label (`shortName`) beside its regular search name. */
@Serializable
data class AlongRouteCategory(
    val id: String,
    val name: String,
    val shortName: String,
    val iconName: String? = null,
    val iconPack: String? = null,
    val iconCategory: String? = null,
)
