package app.parchment.views.debug

import app.parchment.types.Bookmark
import app.parchment.types.FrequentType

/** `--ei frequents-fixture <n>`: up to six frequents, with a long custom name and one without an address. */
object FrequentsFixture {
    private val all = listOf(
        Bookmark("f1", mapOf("osm" to "node/1"), "Home", "1600 Pennsylvania Ave NW, Washington", 38.8977, -77.0365, frequentType = FrequentType.HOME),
        Bookmark("f2", mapOf("osm" to "node/2"), "Office", "350 5th Ave, New York", 40.7484, -73.9857, frequentType = FrequentType.WORK),
        Bookmark("f3", mapOf("osm" to "node/3"), "Gym", "100 Main St", 39.9526, -75.1652, frequentType = FrequentType.CUSTOM),
        Bookmark("f4", mapOf("osm" to "node/4"), "MIT", "77 Massachusetts Ave, Cambridge", 42.3601, -71.0942, frequentType = FrequentType.SCHOOL),
        Bookmark("f5", mapOf("osm" to "node/5"), "Grandma and Grandpa's lake house", "4821 North Lakeshore Scenic Drive, Traverse City", 44.7631, -85.6206, frequentType = FrequentType.CUSTOM),
        Bookmark("f6", mapOf("osm" to "node/6"), "Climbing", null, 39.96, -75.17, frequentType = FrequentType.CUSTOM),
    )

    fun bookmarks(count: Int): List<Bookmark> = all.take(count)
}
