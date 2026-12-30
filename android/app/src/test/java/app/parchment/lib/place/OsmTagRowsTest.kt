package app.parchment.lib.place

import app.parchment.lib.i18n.Translate
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The value formatting and grouping in the web's OsmTagsWidget. */
class OsmTagRowsTest {
    private val t: Translate = Translate { key, args, _ -> if (key.startsWith("place.osmTags.labels.")) key else key + args.values.joinToString("") }
    private val metric = OsmTagFormatter(t, metric = true, locale = Locale.US)

    @Test fun `formats values`() {
        assertEquals("https://x.org" to "https://x.org", metric.value("website", "https://x.org"))
        assertEquals("12 m", metric.value("height", "12").first)
        assertEquals("39 ft", OsmTagFormatter(t, metric = false).value("height", "12 m").first)
        assertEquals("June 1985", metric.value("start_date", "1985-06").first)
        assertEquals("Italian, Pizza Place", metric.value("cuisine", "italian;pizza_place").first)
        assertEquals("place.osmTags.speedLimit30", metric.value("maxspeed", "30").first)
        assertEquals("general.yes", metric.value("covered", "yes").first)
        assertEquals("place.osmTags.values.limited", metric.value("wheelchair", "limited").first)
        assertEquals("Two Tier", metric.value("bicycle_parking", "two-tier").first)
        assertEquals("0", metric.value("level", "0").first)
    }

    @Test fun `numbers floors from the chosen ground floor`() {
        val oneBased = OsmTagFormatter(t, metric = true, floors = FloorNumbering.OneBased, locale = Locale.US)
        assertEquals("1", oneBased.value("level", "0").first)
        assertEquals("0", oneBased.value("level", "-1").first)
        assertEquals("3", oneBased.value("level", "2;3").first)
        assertEquals("Mezzanine", oneBased.value("level", "mezzanine").first)
        assertEquals("0", oneBased.value("capacity", "0").first)
        assertNull(FloorNumbering.ZeroBased.level("3"))
    }

    @Test fun `falls back to English labels when untranslated`() {
        assertEquals("Parking Type", metric.label("bicycle_parking"))
    }

    @Test fun `lays out groups`() {
        val groups = metric.groups(linkedMapOf("capacity" to "4", "bicycle_parking:count" to "2", "payment:cash" to "yes", "payment:cards" to "no"))
        assertEquals(listOf("capacity", "bicycle_parking", "payment"), groups.map { it.id })
        assertEquals("Parking Type · Count", groups[1].rows.single().label)
        assertNull(groups[1].caption)
        assertEquals("Payment", groups[2].caption)
        assertEquals(listOf("Cash", "Cards"), groups[2].rows.map { it.label })
    }
}
