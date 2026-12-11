package app.parchment.lib.directions

// The web's lib/directions/climbs.ts: the climbs on an elevation profile, categorised as Strava does.

enum class ClimbCategory(val id: String) { HC("HC"), One("1"), Two("2"), Three("3"), Four("4") }

data class Climb(
    val startDistance: Double,
    val endDistance: Double,
    val length: Double,
    val gain: Double,
    /** Percent. */
    val averageGrade: Double,
    /** Percent, steepest over any 100 m of the climb. */
    val maxGrade: Double,
    /** Length (m) × average grade (%). */
    val score: Double,
    val category: ClimbCategory?,
)

private const val MIN_LENGTH = 300.0
private const val MIN_GAIN = 15.0
private const val MIN_GRADE = 3.0
private const val STEEPEST_WINDOW = 100.0

private val CATEGORY_FLOORS = listOf(
    ClimbCategory.HC to 80_000.0,
    ClimbCategory.One to 64_000.0,
    ClimbCategory.Two to 32_000.0,
    ClimbCategory.Three to 16_000.0,
    ClimbCategory.Four to 8_000.0,
)

fun climbCategory(score: Double): ClimbCategory? = CATEGORY_FLOORS.firstOrNull { score >= it.second }?.first

/** How far the road may fall back from the top so far before the climb is over. */
private fun dipTolerance(gain: Double) = minOf(40.0, maxOf(10.0, gain * 0.15))

/** How far it may run without a new high point before the climb is over. */
private fun flatTolerance(length: Double) = maxOf(500.0, length * 0.25)

private fun steepest(samples: List<ProfilePoint>, from: Int, to: Int): Double {
    var best = 0.0
    var j = from
    for (i in from until to) {
        while (j < to && samples[j].distance - samples[i].distance < STEEPEST_WINDOW) j++
        val span = samples[j].distance - samples[i].distance
        if (span > 0) best = maxOf(best, (samples[j].elevation - samples[i].elevation) / span * 100)
        if (j == to) break
    }
    return best
}

/** A climb runs from a low point to the highest point reached before the smoothed road drops or levels off for good. */
fun detectClimbs(data: List<ProfilePoint>): List<Climb> {
    if (data.size < 2) return emptyList()
    val total = data.last().distance - data.first().distance
    val samples = smoothedProfile(data, (total / 3000).coerceIn(10.0, 50.0), GRADE_SMOOTHING)
    val climbs = mutableListOf<Climb>()
    var i = 0
    while (i < samples.size - 1) {
        if (samples[i + 1].elevation <= samples[i].elevation) {
            i++
            continue
        }
        val start = i
        var peak = i
        for (j in i + 1 until samples.size) {
            val e = samples[j].elevation
            if (e > samples[peak].elevation) {
                peak = j
                continue
            }
            val gain = samples[peak].elevation - samples[start].elevation
            val length = samples[peak].distance - samples[start].distance
            if (e <= samples[start].elevation || samples[peak].elevation - e > dipTolerance(gain) ||
                samples[j].distance - samples[peak].distance > flatTolerance(length)
            ) break
        }
        val length = samples[peak].distance - samples[start].distance
        val gain = samples[peak].elevation - samples[start].elevation
        val grade = if (length > 0) gain / length * 100 else 0.0
        if (length >= MIN_LENGTH && gain >= MIN_GAIN && grade >= MIN_GRADE) {
            val score = length * grade
            climbs += Climb(
                samples[start].distance, samples[peak].distance, length, gain, grade,
                maxOf(grade, steepest(samples, start, peak)), score, climbCategory(score),
            )
        }
        i = maxOf(peak, i + 1)
    }
    return climbs
}
