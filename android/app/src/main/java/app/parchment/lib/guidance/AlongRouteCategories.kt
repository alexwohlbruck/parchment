package app.parchment.lib.guidance

import app.parchment.lib.directions.canonicalMode
import app.parchment.types.CategoryResult
import kotlinx.serialization.Serializable

/**
 * The categories offered for searching ahead (`GET /search/along-route/categories`), in display order for each way
 * of travelling. Each is a regular search category, a preset or a group such as `group/food`.
 */
@Serializable
data class AlongRouteCategories(
    val driving: List<CategoryResult> = emptyList(),
    val cycling: List<CategoryResult> = emptyList(),
    val walking: List<CategoryResult> = emptyList(),
) {
    fun categoriesFor(mode: String): List<CategoryResult> = when (canonicalMode(mode)) {
        "cycling" -> cycling
        "walking" -> walking
        else -> driving
    }
}
