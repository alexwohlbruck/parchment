package app.parchment.lib.osm

import app.parchment.lib.notes.NoteTiles
import app.parchment.lib.notes.NotesCache
import app.parchment.lib.quickedit.FieldGroups
import app.parchment.lib.quickedit.FieldGroups.SectionId
import app.parchment.lib.quickedit.FieldWidget
import app.parchment.lib.quickedit.TagEdits
import app.parchment.types.FieldDefinition
import app.parchment.types.OsmNote
import app.parchment.types.OsmNoteComment
import app.parchment.types.PresetSummary
import app.parchment.types.TagChange
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private fun field(id: String, key: String = id, type: String = "text", label: String = id, primary: Boolean = true) =
    FieldDefinition(id = id, key = key, type = type, label = label, primary = primary)

class NoteTilesTest {
    @Test fun listsEveryHalfDegreeTileABboxOverlaps() {
        assertEquals(listOf("-149:80", "-149:81", "-148:80", "-148:81"), NoteTiles.tiles(NoteTiles.Bbox(-74.1, 40.1, -73.9, 40.6)))
    }

    @Test fun returnsATilesBoundsAndWritesTheApiBbox() {
        assertEquals(NoteTiles.Bbox(-74.5, 40.0, -74.0, 40.5), NoteTiles.bboxOf("-149:80"))
        assertEquals("-74.1,40,-73.9,40.2", NoteTiles.string(NoteTiles.Bbox(-74.1, 40.0, -73.9, 40.2)))
    }
}

class NotesCacheTest {
    private fun note(id: Long, created: String, lat: Double = 0.0, lng: Double = 0.0) = OsmNote(id, lat, lng, "open", emptyList(), created)

    @Test fun fetchesOnlyTilesNotSeenInADay() {
        val now = 1_000_000_000L
        val cache = NotesCache().markLoaded(listOf("0:0"), now - NotesCache.TTL_MS - 1).markLoaded(listOf("1:0"), now)
        assertEquals(listOf("0:0"), cache.unloadedTiles(NoteTiles.Bbox(0.1, 0.1, 0.9, 0.4), now))
    }

    @Test fun keepsTheNewestFiveHundred() {
        val notes = (0L until 501L).map { note(it, "2026-01-01 00:%02d:%02d UTC".format(it / 60, it % 60)) }
        val cache = NotesCache().merge(notes, 0)
        assertEquals(NotesCache.MAX_NOTES, cache.notes.size)
        assertNull(cache.notes[0])
        assertTrue(500L in cache.notes)
    }

    @Test fun returnsOnlyNotesInsideTheBox() {
        val cache = NotesCache().merge(listOf(note(1, "a", 35.2, -80.8), note(2, "b", 40.0, -74.0)), 0)
        assertEquals(listOf(1L), cache.notesIn(NoteTiles.Bbox(-81.0, 35.0, -80.0, 36.0)).map { it.id })
    }
}

class NoteCommentTest {
    @Test fun aWordlessResolveIsACaption() {
        assertTrue(OsmNoteComment(date = "", action = "closed").isBareAction)
        assertFalse(OsmNoteComment(date = "", action = "closed", text = "on the map").isBareAction)
        assertFalse(OsmNoteComment(date = "", action = "commented").isBareAction)
    }

    @Test fun readsOsmDates() {
        assertEquals(1_796_747_418_000L, OsmNoteComment.parseOsmDate("2026-12-08 16:30:18 UTC"))
    }
}

class FieldGroupsTest {
    private val dependent = listOf(
        field("internet_access", type = "combo"),
        field("internet_access/fee", key = "internet_access:fee", type = "combo"),
        field("drive_through", type = "check"),
        field("opening_hours/drive_through", key = "opening_hours:drive_through", type = "combo"),
    )

    @Test fun sortsFieldsByWhatTheyDescribe() {
        assertEquals(SectionId.Basics, FieldGroups.sectionFor(field("name")))
        assertEquals(SectionId.Features, FieldGroups.sectionFor(field("outdoor_seating", type = "check")))
        assertEquals(SectionId.Hours, FieldGroups.sectionFor(field("opening_hours")))
        assertEquals(SectionId.Address, FieldGroups.sectionFor(field("address", type = "address")))
        assertEquals(SectionId.Contact, FieldGroups.sectionFor(field("phone")))
        assertEquals(SectionId.More, FieldGroups.sectionFor(field("fhrs", primary = false)))
    }

    @Test fun hidesADependentFieldUntilItsDependencySaysItApplies() {
        val fee = dependent[1]
        assertFalse(FieldGroups.isVisible(fee, dependent, emptyMap()))
        assertTrue(FieldGroups.isVisible(fee, dependent, mapOf("internet_access" to "wlan")))
        assertFalse(FieldGroups.isVisible(fee, dependent, mapOf("internet_access" to "no")))
        assertTrue(FieldGroups.isVisible(fee, dependent, mapOf("internet_access:fee" to "no")))
        assertTrue(FieldGroups.isVisible(dependent[0], dependent, emptyMap()))
        assertFalse(FieldGroups.isVisible(dependent[3], dependent, mapOf("opening_hours" to "24/7")))
        assertTrue(FieldGroups.isVisible(dependent[3], dependent, mapOf("drive_through" to "yes")))
    }

    @Test fun groupsInAFixedOrderOnceEach() {
        val sections = FieldGroups.group(listOf(field("phone"), field("name"), field("outdoor_seating", type = "check"), field("name")), mapOf("name" to "Taco Bell"))
        assertEquals(listOf(SectionId.Basics, SectionId.Features, SectionId.Contact), sections.map { it.id })
        assertEquals(1, sections[0].fields.size)
        assertEquals(1, sections[0].filled)
    }

    @Test fun findsValuesAcrossAddressAndPrefixedKeys() {
        assertTrue(FieldGroups.hasValue(field("address", key = "addr", type = "address"), mapOf("addr:city" to "Charlotte")))
        assertTrue(FieldGroups.hasValue(field("payment_multi", key = "payment", type = "multiCombo"), mapOf("payment:cash" to "yes")))
    }

    @Test fun previewsSayWhatASectionHolds() {
        val features = FieldGroups.Section(SectionId.Features, listOf(field("outdoor_seating", type = "check", label = "Outdoor Seating"), field("drive_through", type = "check", label = "Drive-Thru")), 0)
        assertEquals("Outdoor Seating", FieldGroups.preview(features, mapOf("outdoor_seating" to "yes", "drive_through" to "no")))
        val address = FieldGroups.Section(SectionId.Address, emptyList(), 0)
        assertEquals("155 New Bern Street, Charlotte", FieldGroups.preview(address, mapOf("addr:housenumber" to "155", "addr:street" to "New Bern Street", "addr:city" to "Charlotte")))
        val more = FieldGroups.Section(SectionId.More, listOf(field("brand", label = "Brand"), field("takeaway", label = "Takeaway"), field("fhrs", key = "fhrs:id", label = "FHRS ID")), 0)
        assertEquals("Brand, Takeaway", FieldGroups.preview(more, mapOf("brand" to "Taco Bell", "takeaway" to "yes")))
        assertEquals("", FieldGroups.preview(FieldGroups.Section(SectionId.Contact, emptyList(), 0), emptyMap()))
    }
}

class FieldWidgetTest {
    @Test fun picksTheWebsControlForEachType() {
        assertEquals(FieldWidget.Hours, FieldWidget.of(field("opening_hours", type = "combo")))
        assertEquals(FieldWidget.Combo, FieldWidget.of(FieldDefinition(id = "x", type = "combo", options = buildJsonObject { put("a", JsonPrimitive("A")) })))
        assertEquals(FieldWidget.Text, FieldWidget.of(field("x", type = "combo")))
        assertEquals(FieldWidget.Multi, FieldWidget.of(field("cuisine", type = "semiCombo")))
        assertEquals(FieldWidget.MultiPrefix, FieldWidget.of(field("payment", type = "multiCombo")))
        assertEquals(FieldWidget.Number, FieldWidget.of(field("capacity", type = "number")))
        assertEquals(FieldWidget.Tel, FieldWidget.of(field("phone", type = "tel")))
        assertEquals(FieldWidget.Text, FieldWidget.of(field("name", type = "localized")))
    }

    @Test fun keepsOptionsInTheServersOrder() {
        val options = buildJsonObject {
            put("yes", JsonPrimitive("Accessible"))
            put("limited", buildJsonObject { put("title", JsonPrimitive("Limited")) })
            put("no", JsonPrimitive("Not Accessible"))
        }
        assertEquals(listOf("yes", "limited", "no"), FieldDefinition(id = "wheelchair", type = "radio", options = options).optionList.map { it.value })
    }

    @Test fun writesBackToTheKeyAlreadyHoldingTheValue() {
        val phone = FieldDefinition(id = "phone", keys = listOf("phone", "contact:phone"), type = "tel")
        assertEquals("contact:phone", FieldWidget.activeKey(phone, mapOf("contact:phone" to "1")))
        assertEquals("phone", FieldWidget.activeKey(phone, emptyMap()))
    }

    @Test fun multiCombosWriteOneKeyPerOption() {
        val payment = field("payment_multi", key = "payment:", type = "multiCombo")
        val tags = mapOf("payment:cash" to "yes", "payment:cards" to "yes", "payment:coins" to "no")
        assertEquals(listOf("cards", "cash"), FieldWidget.prefixValues(payment, tags))
        assertEquals(listOf("payment:cards" to null, "payment:cash" to "yes", "payment:visa" to "yes"), FieldWidget.prefixWrites(payment, tags, listOf("cash", "visa")))
    }

    @Test fun checksCycleThroughThreeStates() {
        assertEquals("yes", FieldWidget.nextCheck(null))
        assertEquals("no", FieldWidget.nextCheck("yes"))
        assertNull(FieldWidget.nextCheck("no"))
        assertEquals(listOf("a", "b", "c"), FieldWidget.multiValues("a; b;;c"))
    }
}

class TagEditsTest {
    private val address = mapOf("addr:housenumber" to "204", "addr:street" to "West 55th Street", "addr:postcode" to "10019")

    private fun preset(id: String, tags: Map<String, String>, add: Map<String, String>? = null) = PresetSummary(id = id, name = id, tags = tags, addTags = add)

    @Test fun addsATypeToABareAddress() {
        assertEquals(address + ("amenity" to "cafe"), TagEdits.retag(address, preset("address", mapOf("addr:*" to "*")), preset("amenity/cafe", mapOf("amenity" to "cafe"))))
    }

    @Test fun swapsTheTypeAndItsAddTags() {
        val result = TagEdits.retag(
            mapOf("amenity" to "fuel", "fuel" to "yes", "compressed_air" to "yes"),
            preset("amenity/fuel", mapOf("amenity" to "fuel"), mapOf("amenity" to "fuel", "fuel" to "yes")),
            preset("shop/convenience", mapOf("shop" to "convenience"), mapOf("shop" to "convenience", "opening_hours" to "24/7")),
        )
        assertEquals(mapOf("compressed_air" to "yes", "shop" to "convenience", "opening_hours" to "24/7"), result)
    }

    @Test fun keepsChangedTagsSkipsWildcardsAndDropsTheChain() {
        assertEquals(mapOf("building" to "retail", "shop" to "clothes"), TagEdits.retag(mapOf("building" to "retail"), preset("building", mapOf("building" to "yes")), preset("shop/clothes", mapOf("shop" to "clothes"))))
        assertEquals(mapOf("building" to "yes", "craft" to "brewery"), TagEdits.retag(mapOf("building" to "yes"), preset("building", mapOf("building" to "*")), preset("craft/brewery", mapOf("shop" to "*", "craft" to "brewery"))))
        val chase = mapOf("amenity" to "bank", "name" to "Chase", "brand" to "Chase", "brand:wikidata" to "Q524629")
        assertEquals(mapOf("name" to "Chase", "amenity" to "cafe"), TagEdits.retag(chase, preset("amenity/bank", mapOf("amenity" to "bank")), preset("amenity/cafe", mapOf("amenity" to "cafe"))))
    }

    @Test fun closingKeepsThePremisesAndMovesTheBusinessUnderDisused() {
        val tags = mapOf(
            "amenity" to "restaurant", "cuisine" to "american", "name" to "Tom's Coney Island", "brand" to "Toms", "brand:wikidata" to "Q1",
            "opening_hours" to "Mo-Su 07:00-22:00", "phone" to "+1 555 0100", "building" to "retail", "building:levels" to "1",
            "addr:housenumber" to "12", "addr:street" to "Main Street", "level" to "0", "wheelchair" to "yes",
        )
        assertEquals(
            mapOf(
                "disused:amenity" to "restaurant", "old_name" to "Tom's Coney Island", "building" to "retail", "building:levels" to "1",
                "addr:housenumber" to "12", "addr:street" to "Main Street", "level" to "0", "check_date" to "2026-12-02",
            ),
            TagEdits.markClosed(tags, "2026-12-02"),
        )
        assertEquals("A;B", TagEdits.markClosed(mapOf("shop" to "books", "name" to "B", "old_name" to "A"), "x")["old_name"])
        assertEquals("A", TagEdits.markClosed(mapOf("shop" to "books", "name" to "A", "old_name" to "A"), "x")["old_name"])
        assertNull(TagEdits.markClosed(mapOf("shop" to "books"), "x")["old_name"])
    }

    @Test fun onlyBusinessesClose() {
        assertTrue(TagEdits.isBusiness(mapOf("shop" to "bakery")))
        assertFalse(TagEdits.isBusiness(mapOf("building" to "yes")))
        assertFalse(TagEdits.isBusiness(mapOf("disused:shop" to "bakery")))
    }

    @Test fun diffListsRemovedAddedAndChangedTags() {
        assertEquals(
            listOf(TagChange("a", "1", null), TagChange("c", "3", "4"), TagChange("d", null, "5")),
            TagEdits.diff(mapOf("a" to "1", "b" to "2", "c" to "3"), mapOf("b" to "2", "c" to "4", "d" to "5")),
        )
    }
}
