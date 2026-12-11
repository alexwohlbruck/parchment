package app.parchment.lib.directions

// The web's lib/directions/route-profile-colors.ts: the categories a trip can be coloured by, shared by the strip, the
// legend and the map.

enum class RouteProfileType(val id: String) { Stress("stress"), Infrastructure("infrastructure"), Surface("surface"), Incline("incline") }

data class ProfileCategory(val labelKey: String, val color: String, val caseColor: String, val group: String)

data class ProfileTabDef(val id: RouteProfileType, val labelKey: String, val modes: List<String>)

/** In menu order; a tab shows when a leg of one of its modes can be coloured. */
val PROFILE_TABS = listOf(
    ProfileTabDef(RouteProfileType.Stress, "directions.colorBy.profiles.stress", listOf("cycling")),
    ProfileTabDef(RouteProfileType.Infrastructure, "directions.colorBy.profiles.infrastructure", listOf("cycling")),
    ProfileTabDef(RouteProfileType.Surface, "directions.colorBy.profiles.surface", listOf("cycling", "walking", "driving")),
    ProfileTabDef(RouteProfileType.Incline, "directions.colorBy.profiles.incline", listOf("cycling", "walking")),
)

private val UNKNOWN = ProfileCategory("directions.colorBy.unknown", "#c1a57b", "#a18559", "unknown")

private fun category(key: String, color: String, case: String, group: String) = ProfileCategory("directions.colorBy.$key", color, case, group)

val SURFACE_CATEGORIES = mapOf(
    "paved_smooth" to category("surface.paved", "#7ca06a", "#426330", "paved"),
    "paved" to category("surface.paved", "#7ca06a", "#426330", "paved"),
    "paved_rough" to category("surface.roughPaved", "#e97f00", "#a54100", "rough"),
    "compacted" to category("surface.compacted", "#e97f00", "#a54100", "rough"),
    "gravel" to category("surface.gravel", "#f86f3b", "#b12b00", "unpaved"),
    "dirt" to category("surface.dirt", "#f86f3b", "#b12b00", "unpaved"),
    "path" to category("surface.path", "#b33c2c", "#761408", "trail"),
    "impassable" to category("surface.impassable", "#b33c2c", "#761408", "trail"),
    "unknown" to UNKNOWN,
)

val INCLINE_CATEGORIES = mapOf(
    "steep_up" to category("incline.steepUp", "#b33c2c", "#761408", "steep_up"),
    "moderate_up" to category("incline.up", "#f86f3b", "#b12b00", "moderate_up"),
    "gentle_up" to category("incline.gentleUp", "#e97f00", "#a54100", "gentle_up"),
    "flat" to category("incline.flat", "#a3c095", "#7ca06a", "flat"),
    "gentle_down" to category("incline.gentleDown", "#7ca06a", "#426330", "gentle_down"),
    "moderate_down" to category("incline.down", "#426330", "#314d21", "moderate_down"),
    "steep_down" to category("incline.steepDown", "#314d21", "#223815", "steep_down"),
    "unknown" to UNKNOWN,
)

/** Coloured from the suitability ramp at a score inside each band, so the legend matches the map layer. */
private fun suitability(key: String, group: String, score: Double) =
    ProfileCategory("directions.colorBy.stress.$key", bikeSuitabilityColor(score), bikeSuitabilityColor(score, 0.35), group)

val STRESS_CATEGORIES = mapOf(
    "very_high" to suitability("veryComfortable", "very_high", 90.0),
    "high" to suitability("comfortable", "high", 72.0),
    "moderate" to suitability("moderate", "moderate", 57.0),
    "low" to suitability("stressful", "low", 40.0),
    "very_low" to suitability("veryStressful", "very_low", 15.0),
    "unknown" to UNKNOWN,
)

val INFRASTRUCTURE_CATEGORIES = mapOf(
    "path" to category("infrastructure.path", "#1f8a5b", "#0f5536", "path"),
    "protected" to category("infrastructure.protected", "#2fa36f", "#17673f", "protected"),
    "lane" to category("infrastructure.lane", "#62c08f", "#2f7f55", "lane"),
    "shared" to category("infrastructure.shared", "#a3cdb6", "#5d8a72", "shared"),
    "none" to category("infrastructure.none", "#8f969c", "#565c61", "none"),
    "unknown" to UNKNOWN,
)

private val FACILITY_GROUPS = mapOf(
    "path" to "path",
    "track" to "protected", "cyclestreet" to "protected",
    "buffered_lane" to "lane", "lane" to "lane",
    "shared_path" to "shared", "busway" to "shared", "advisory" to "shared", "shoulder" to "shared", "sharrow" to "shared",
    "none" to "none",
)

fun getInfrastructureCategory(facility: String?): ProfileCategory = INFRASTRUCTURE_CATEGORIES.getValue(FACILITY_GROUPS[facility] ?: "unknown")

fun getSurfaceCategory(surface: String): ProfileCategory = SURFACE_CATEGORIES[surface] ?: UNKNOWN

/** An average slope (%) as its incline band. */
fun getInclineCategory(averageSlope: Double?): ProfileCategory = INCLINE_CATEGORIES.getValue(
    when {
        averageSlope == null -> "unknown"
        averageSlope >= 8 -> "steep_up"
        averageSlope >= 4 -> "moderate_up"
        averageSlope >= 1 -> "gentle_up"
        averageSlope > -1 -> "flat"
        averageSlope > -4 -> "gentle_down"
        averageSlope > -8 -> "moderate_down"
        else -> "steep_down"
    },
)

/** GraphHopper's `bike_priority` (higher is friendlier) as a comfort band; an edge you must walk is the worst. */
fun getStressCategory(bikePriority: Double?, getOffBike: Boolean?): ProfileCategory = STRESS_CATEGORIES.getValue(
    when {
        getOffBike == true -> "very_low"
        bikePriority == null -> "unknown"
        bikePriority >= 1.2 -> "very_high"
        bikePriority >= 1.0 -> "high"
        bikePriority >= 0.9 -> "moderate"
        bikePriority >= 0.7 -> "low"
        else -> "very_low"
    },
)

/** A suitability score's band, drawn in the score's own colour as on the map layer. */
fun getSuitabilityCategory(score: Double): ProfileCategory {
    val band = when {
        score >= 80 -> "very_high"
        score >= 65 -> "high"
        score >= 50 -> "moderate"
        score >= 30 -> "low"
        else -> "very_low"
    }
    return STRESS_CATEGORIES.getValue(band).copy(color = bikeSuitabilityColor(score), caseColor = bikeSuitabilityColor(score, 0.35))
}

fun getEdgeCategory(profile: RouteProfileType, edge: RouteEdgeSegment): ProfileCategory = when (profile) {
    RouteProfileType.Surface -> getSurfaceCategory(edge.surface ?: "unknown")
    RouteProfileType.Incline -> getInclineCategory(edge.averageSlope)
    RouteProfileType.Stress -> edge.bikeSuitability?.let(::getSuitabilityCategory) ?: getStressCategory(edge.bikePriority, edge.getOffBike)
    RouteProfileType.Infrastructure -> getInfrastructureCategory(edge.bikeFacility)
}

/** The edge's colour under [profile]; an unknown edge takes [fallback] when there is one. */
fun getEdgeColor(profile: RouteProfileType, edge: RouteEdgeSegment, fallback: String? = null): String {
    val category = getEdgeCategory(profile, edge)
    return if (fallback != null && category.group == "unknown") fallback else category.color
}

fun getEdgeCaseColor(profile: RouteProfileType, edge: RouteEdgeSegment, fallback: String? = null): String {
    val category = getEdgeCategory(profile, edge)
    return if (fallback != null && category.group == "unknown") fallback else category.caseColor
}
