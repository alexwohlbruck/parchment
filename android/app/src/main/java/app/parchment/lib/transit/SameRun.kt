package app.parchment.lib.transit

// The server's lib/transit/same-run.ts.

private val SHAPE_SUFFIX = Regex("(\\.\\.[NS])[0-9A-Z]*$")

/** NYC subway realtime names a run without the timetable's shape suffix: `054550_A..S` for `054550_A..S57R`. */
private fun withoutShape(tripId: String) = tripId.replace(SHAPE_SUFFIX, "$1")

/** A timetable run id (`{date}_{time}_{feed}_{trip}`, or a bare trip) and a realtime vehicle's trip name the same run. */
fun sameRun(timetableTripId: String, vehicleTripId: String): Boolean {
    val run = withoutShape(timetableTripId)
    val vehicle = withoutShape(vehicleTripId)
    return run == vehicle || run.endsWith("_$vehicle")
}
