package app.parchment.lib.guidance

/** The style's entrance, lift and door signs, outdoors and on floor plans. */
val FIXTURE_LAYERS = listOf("Fixture dots", "Fixtures", "Indoor fixtures")

/** Hides the fixture signs while guiding, except through a station, where they mark the way. */
fun withGuidanceFixtures(visibility: Map<String, Boolean>, guiding: Boolean, stationStep: Boolean): Map<String, Boolean> {
    val hidden = guiding && !stationStep
    return visibility + FIXTURE_LAYERS.associateWith { (visibility[it] ?: true) && !hidden }
}
