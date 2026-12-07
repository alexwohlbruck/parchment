package app.parchment.lib.search

import app.parchment.lib.i18n.Translate
import app.parchment.lib.place.isPlaceOpenAt
import app.parchment.lib.place.isPlaceOpenUntil
import app.parchment.types.AttributedValue
import app.parchment.types.CategoryFieldDefinition
import app.parchment.types.Coordinates
import app.parchment.types.IntentCategory
import app.parchment.types.OpeningHours
import app.parchment.types.OpeningTime
import app.parchment.types.Place
import app.parchment.types.PlaceGeometry
import app.parchment.types.PlaceRatings
import app.parchment.types.QueryIntent
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The web's hours-filter, filter-query, query-intent and place-hours (open at / until) tests, and the filters and sorts. */
class SearchFiltersTest {
    private val en = mapOf(
        "search.hours.openNow" to "Open now",
        "search.hours.at" to "At {time}",
        "search.hours.until" to "Until {time}",
        "search.hours.dayAt" to "{day} at {time}",
        "search.hours.dayUntil" to "{day} until {time}",
    )
    private val t = Translate { key, args, _ ->
        args.entries.fold(en[key] ?: key) { text, (name, value) -> text.replace("{$name}", value) }
    }
    private val utc = ZoneId.of("UTC")
    private fun at(iso: String) = Instant.parse(iso)

    @Test fun `hours filters round-trip and label`() {
        val cases = listOf(
            Triple("now", HoursFilter.Now, "Open now"),
            Triple("until@22:00", HoursFilter.Timed(HoursMode.Until, "22:00", null), "Until 10 PM"),
            Triple("at@06:30", HoursFilter.Timed(HoursMode.At, "06:30", null), "At 6:30 AM"),
            Triple("at@09:00@6", HoursFilter.Timed(HoursMode.At, "09:00", 6), "Sat at 9 AM"),
            Triple("until@00:00@5", HoursFilter.Timed(HoursMode.Until, "00:00", 5), "Fri until 12 AM"),
        )
        for ((raw, filter, label) in cases) {
            assertEquals(filter, parseHoursFilter(raw))
            assertEquals(raw, serializeHoursFilter(filter))
            assertEquals(label, hoursFilterLabel(filter, t, Locale.US, use24Hour = false))
        }
    }

    @Test fun `rejects malformed hours filters`() {
        listOf("", "1", "until", "until@25:00", "at@9:00", "at@09:00@7", null).forEach { assertNull(parseHoursFilter(it)) }
    }

    @Test fun `weekday labels come from the locale, Sunday first`() {
        assertEquals(listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"), (0..6).map { weekdayLabel(it, Locale.US) })
    }

    @Test fun `dialled times snap to five minutes`() {
        assertEquals("09:05", roundToStep("09:03"))
        assertEquals("00:00", roundToStep("23:58"))
    }

    private val cafe = OpeningHours(listOf(OpeningTime(1, "07:00", "22:00")))
    private val bar = OpeningHours(listOf(OpeningTime(6, "22:00", "02:00")))
    private val split = OpeningHours(listOf(OpeningTime(1, "07:00", "14:00"), OpeningTime(1, "17:00", "23:00")))

    @Test fun `open at a named day and time`() {
        assertEquals(true, isPlaceOpenAt(cafe, "09:00", 1, "UTC", deviceZone = utc))
        assertEquals(false, isPlaceOpenAt(cafe, "06:30", 1, "UTC", deviceZone = utc))
        assertEquals(false, isPlaceOpenAt(cafe, "09:00", 2, "UTC", deviceZone = utc))
        assertEquals(true, isPlaceOpenAt(bar, "01:00", 0, "UTC", deviceZone = utc))
        assertEquals(false, isPlaceOpenAt(bar, "01:00", 6, "UTC", deviceZone = utc))
    }

    @Test fun `open at with no day reads a passed time as tomorrow's, on the place's clock`() {
        assertEquals(true, isPlaceOpenAt(cafe, "09:00", null, "UTC", at("2026-08-16T23:00:00Z"), utc))
        assertEquals(false, isPlaceOpenAt(cafe, "09:00", null, "UTC", at("2026-08-17T23:00:00Z"), utc))
        assertEquals(true, isPlaceOpenAt(cafe, "21:30", null, "America/New_York", at("2026-08-18T00:30:00Z"), utc))
        assertEquals(false, isPlaceOpenAt(cafe, "21:30", null, "UTC", at("2026-08-18T00:30:00Z"), utc))
    }

    @Test fun `open until from now needs the place open all the way`() {
        val mon15 = at("2026-08-17T15:00:00Z")
        assertEquals(true, isPlaceOpenUntil(cafe, "21:00", null, "UTC", mon15, utc))
        assertEquals(true, isPlaceOpenUntil(cafe, "22:00", null, "UTC", mon15, utc))
        assertEquals(false, isPlaceOpenUntil(cafe, "22:30", null, "UTC", mon15, utc))
        assertEquals(false, isPlaceOpenUntil(split, "22:00", null, "UTC", mon15, utc))
        assertEquals(true, isPlaceOpenUntil(bar, "01:00", null, "UTC", at("2026-08-22T23:00:00Z"), utc))
        assertEquals(false, isPlaceOpenUntil(bar, "03:00", null, "UTC", at("2026-08-22T23:00:00Z"), utc))
        assertEquals(true, isPlaceOpenUntil(bar, "02:00", null, "UTC", at("2026-08-23T01:00:00Z"), utc))
        assertEquals(true, isPlaceOpenUntil(cafe, "22:00", null, "America/New_York", at("2026-08-17T23:00:00Z"), utc))
        assertEquals(false, isPlaceOpenUntil(cafe, "22:00", null, "UTC", at("2026-08-17T23:00:00Z"), utc))
    }

    @Test fun `open until on a named day runs to the time or later`() {
        assertEquals(true, isPlaceOpenUntil(cafe, "22:00", 1, "UTC"))
        assertEquals(false, isPlaceOpenUntil(cafe, "22:30", 1, "UTC"))
        assertEquals(false, isPlaceOpenUntil(cafe, "06:00", 1, "UTC"))
        assertEquals(false, isPlaceOpenUntil(cafe, "21:00", 2, "UTC"))
        assertEquals(true, isPlaceOpenUntil(split, "22:00", 1, "UTC"))
        assertEquals(true, isPlaceOpenUntil(bar, "01:00", 6, "UTC"))
        assertEquals(false, isPlaceOpenUntil(bar, "03:00", 6, "UTC"))
        assertEquals(false, isPlaceOpenUntil(bar, "01:00", 0, "UTC"))
    }

    @Test fun `no schedule has no answer, closed is false and around the clock is true`() {
        assertNull(isPlaceOpenUntil(null, "22:00", null, "UTC"))
        assertEquals(true, isPlaceOpenUntil(OpeningHours(isOpen24x7 = true), "22:00", null, "UTC"))
        assertEquals(false, isPlaceOpenAt(OpeningHours(isTemporarilyClosed = true), "22:00", 1, "UTC"))
    }

    private val defs = listOf(
        FilterDef("wifi", FilterType.Toggle, "Wifi", match = { _, _ -> true }),
        FilterDef("cuisine", FilterType.MultiSelect, "Cuisine", match = { _, _ -> true }),
        FilterDef("hours", FilterType.Custom, "Hours", match = { _, _ -> true }),
    )

    @Test fun `filters to query leave out defaults and write each kind in its form`() {
        assertEquals(emptyMap<String, String>(), filtersToQuery(defs, mapOf("wifi" to emptyList(), "cuisine" to emptyList()), "relevance"))
        assertEquals(
            mapOf("sort" to "distance", "f.wifi" to "1", "f.cuisine" to "thai,pizza", "f.hours" to "now"),
            filtersToQuery(defs, mapOf("wifi" to listOf("1"), "cuisine" to listOf("thai", "pizza"), "hours" to listOf("now")), "distance"),
        )
    }

    @Test fun `parse filter params`() {
        assertNull(parseFilterParam("q", "coffee", defs))
        assertNull(parseFilterParam("f.unknown", "1", defs))
        assertEquals("wifi" to listOf("1"), parseFilterParam("f.wifi", "1", defs))
        assertEquals("wifi" to listOf("1"), parseFilterParam("f.wifi", "yes", defs))
        assertEquals("wifi" to emptyList<String>(), parseFilterParam("f.wifi", "0", defs))
        assertEquals("cuisine" to listOf("thai", "pizza"), parseFilterParam("f.cuisine", "thai,,pizza", defs))
        assertEquals("hours" to listOf("now"), parseFilterParam("f.hours", "now", defs))
        assertEquals("hours" to listOf("now"), parseFilterParam("f.openNow", "1", emptyList()))
    }

    @Test fun `filter params round-trip`() {
        val filters = mapOf("wifi" to listOf("1"), "cuisine" to listOf("thai", "pizza"), "hours" to listOf("now"))
        val back = filtersToQuery(defs, filters, "relevance").mapNotNull { (k, v) -> parseFilterParam(k, v, defs) }.toMap()
        assertEquals(filters, back)
    }

    @Test fun `intent filters carry hours and tags`() {
        val browse = QueryIntent(QueryIntent.BROWSE, IntentCategory("amenity/cafe", "Cafe"), tags = mapOf("internet_access" to "wlan", "internet_access:fee" to "no"), openNow = true)
        assertEquals(mapOf("hours" to "now", "tag:internet_access" to "wlan", "tag:internet_access:fee" to "no"), intentFilters(browse))
        assertEquals(mapOf("hours" to "until@22:00"), intentFilters(QueryIntent(QueryIntent.BROWSE, openUntil = "22:00")))
        assertEquals(mapOf("hours" to "at@06:00"), intentFilters(QueryIntent(QueryIntent.BROWSE, openAt = "06:00")))
        assertEquals(emptyMap<String, String>(), intentFilters(QueryIntent(residual = "starbucks")))
    }

    private val fields = listOf(
        CategoryFieldDefinition("outdoor_seating", "outdoor_seating", "check", "Outdoor Seating"),
        CategoryFieldDefinition("access", "access", "combo", "Access", mapOf("yes" to JsonPrimitive("Public"))),
        CategoryFieldDefinition("cuisine", "cuisine", "semiCombo", "Cuisine", mapOf("coffee_shop" to JsonPrimitive("Coffee Shop"), "donut" to buildJsonObject { put("title", "Donuts") }, "thai" to JsonPrimitive(""))),
        CategoryFieldDefinition("smoking", "smoking", "combo", "Smoking", mapOf("no" to JsonPrimitive("No"))),
        CategoryFieldDefinition("smoking2", "smoking", "radio", "Smoking", mapOf("no" to JsonPrimitive("No"))),
        CategoryFieldDefinition("name", "name", "localized", "Name"),
        CategoryFieldDefinition("brand", "brand", "combo", "Brand"),
    )

    private fun place(tags: Map<String, String>, lat: Double = 0.0, rating: Double? = null, hours: OpeningHours? = null) = Place(
        id = tags.toString() + lat,
        tags = tags,
        geometry = AttributedValue(PlaceGeometry("point", Coordinates(lat, 0.0))),
        ratings = rating?.let { PlaceRatings(AttributedValue(it), AttributedValue(1.0)) },
        openingHours = hours?.let { AttributedValue(it) },
        timezone = "UTC",
    )

    @Test fun `generates filters from filterable fields, skipping built-ins and repeats`() {
        val generated = generateFiltersFromFields(fields)
        assertEquals(listOf("tag:outdoor_seating", "tag:cuisine", "tag:smoking"), generated.map { it.id })
        assertEquals(listOf(FilterType.Toggle, FilterType.MultiSelect, FilterType.Select), generated.map { it.type })
        assertEquals("Outdoor Seating", generated[0].label)
        assertEquals(listOf("Coffee Shop", "Donuts", "Thai"), generated[1].options.map { it.label })
    }

    @Test fun `each filter matches and narrows the server search`() {
        val (seating, cuisine, smoking) = generateFiltersFromFields(fields)
        assertTrue(seating.match(place(mapOf("outdoor_seating" to "yes")), listOf("1")))
        assertFalse(seating.match(place(emptyMap()), listOf("1")))
        assertEquals(ServerFilter(tags = mapOf("outdoor_seating" to "yes")), seating.toServerFilter!!(listOf("1")))
        assertTrue(cuisine.match(place(mapOf("cuisine" to "thai; donut")), listOf("donut")))
        assertNull(cuisine.toServerFilter)
        assertTrue(smoking.match(place(mapOf("smoking" to "no")), listOf("no")))

        val builtIns = filterDefinitions(t)
        val access = builtIns.first { it.id == "access" }
        val fee = builtIns.first { it.id == "fee" }
        assertTrue(access.match(place(mapOf("access" to "customers")), listOf("customers", "yes")))
        assertFalse(access.match(place(emptyMap()), listOf("yes")))
        assertEquals(ServerFilter(mapOf("access" to JsonArray(listOf(JsonPrimitive("yes"))))), access.toServerFilter!!(listOf("yes")))
        assertTrue(fee.match(place(mapOf("fee" to "no")), listOf("free")))
        assertEquals(ServerFilter(mapOf("fee" to JsonPrimitive("yes"))), fee.toServerFilter!!(listOf("paid")))
        assertNull(fee.toServerFilter!!(emptyList()))
    }

    @Test fun `sorts by distance and rating, keeping unrated last`() {
        val sorts = sortDefinitions(t)
        val near = place(mapOf("a" to "1"), lat = 1.0, rating = 0.6)
        val far = place(mapOf("b" to "1"), lat = 5.0, rating = 0.9)
        val unrated = place(mapOf("c" to "1"), lat = 3.0)
        val results = listOf(far, unrated, near)
        val ctx = SortContext(Coordinates(0.0, 0.0))
        assertEquals(listOf(near, unrated, far), filterResults(results, emptyList(), emptyMap(), sorts.first { it.id == "distance" }, ctx))
        assertEquals(listOf(far, near, unrated), filterResults(results, emptyList(), emptyMap(), sorts.first { it.id == "rating" }, ctx))
        assertEquals(results, filterResults(results, emptyList(), emptyMap(), sorts.first(), ctx))
        assertFalse(sorts.first { it.id == "rating" }.isAvailable(listOf(unrated)))
    }

    @Test fun `an hours filter keeps matches ahead of places without hours`() {
        val now = at("2026-08-17T15:00:00Z")
        val open = place(mapOf("o" to "1"), hours = cafe)
        val unknown = place(mapOf("u" to "1"))
        val closed = place(mapOf("c" to "1"), hours = bar)
        val defs = filterDefinitions(t) { now }
        val filters = mapOf(HOURS_FILTER_ID to listOf("now"))
        val filtered = filterResults(listOf(unknown, closed, open), defs, filters, null, SortContext(Coordinates(0.0, 0.0)), now)
        assertEquals(listOf(open, unknown), filtered)
        assertEquals(1, unlistedHoursStart(filtered, filters, now))
        assertEquals(HoursPreview(1, 1), previewHoursFilter(listOf(unknown, closed, open), defs, emptyMap(), "now", now))
    }

    @Test fun `server params send only what is set`() {
        val defs = filterDefinitions(t) + generateFiltersFromFields(fields)
        val sorts = sortDefinitions(t)
        val (sort, filter, tags) = serverFilterParams(defs, mapOf("hours" to listOf("now"), "tag:outdoor_seating" to listOf("1")), sorts.first())
        assertEquals("relevance", sort)
        assertEquals(mapOf("hasHours" to JsonPrimitive(true)), filter)
        assertEquals(mapOf("outdoor_seating" to "yes"), tags)
        val (_, noFilter, noTags) = serverFilterParams(defs, emptyMap(), sorts.first { it.id == "rating" })
        assertNull(noFilter)
        assertNull(noTags)
    }
}
