package app.parchment.lib.osm

import app.parchment.lib.quickedit.AddressTags
import app.parchment.lib.quickedit.AddressTags.StreetLine
import app.parchment.lib.quickedit.TagUpgrades
import app.parchment.types.Address
import app.parchment.types.TagChange
import app.parchment.types.TagUpgrade
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** `address-tags.test.ts`. */
class AddressTagsTest {
    @Test fun splitsAHouseNumberFromTheStreet() {
        assertEquals(StreetLine("155", "New Bern Street"), AddressTags.splitStreetLine("155 New Bern Street"))
    }

    @Test fun keepsSuffixedAndRangedNumbersWithTheHouseNumber() {
        assertEquals("12a", AddressTags.splitStreetLine("12a Baker Street").housenumber)
        assertEquals("10-12", AddressTags.splitStreetLine("10-12 High Street").housenumber)
    }

    @Test fun treatsAStreetWithNoLeadingNumberAsAllStreet() {
        assertEquals(StreetLine(street = "Unter den Linden"), AddressTags.splitStreetLine("Unter den Linden"))
    }

    @Test fun returnsNothingForAnEmptyLine() {
        assertEquals(StreetLine(), AddressTags.splitStreetLine(null))
    }

    @Test fun mapsAGeocoderAddressOntoAddrTags() {
        val address = Address(street1 = "155 New Bern Street", locality = "Charlotte", region = "NC", postalCode = "28203", countryCode = "us")
        assertEquals(
            mapOf(
                "addr:housenumber" to "155",
                "addr:street" to "New Bern Street",
                "addr:city" to "Charlotte",
                "addr:state" to "NC",
                "addr:postcode" to "28203",
                "addr:country" to "US",
            ),
            AddressTags.tags(address),
        )
    }

    @Test fun omitsPartsTheGeocoderDidNotProvide() {
        assertEquals(mapOf("addr:city" to "Charlotte"), AddressTags.tags(Address(locality = "Charlotte")))
    }

    @Test fun keepsTheSecondStreetLineAsTheUnit() {
        assertEquals(
            mapOf("addr:housenumber" to "1220", "addr:street" to "South Tryon Street", "addr:unit" to "Suite 110"),
            AddressTags.tags(Address(street1 = "1220 South Tryon Street", street2 = "Suite 110")),
        )
    }

    @Test fun prefersTheProviderFormattedLine() {
        assertEquals("155 New Bern St, Charlotte", AddressTags.line(Address(formatted = "155 New Bern St, Charlotte")))
    }

    @Test fun composesALineWhenTheProviderOmitsOne() {
        assertEquals("155 New Bern Street, Charlotte, 28209", AddressTags.line(Address(street1 = "155 New Bern Street", locality = "Charlotte", postalCode = "28209")))
    }

    @Test fun summarisesTheFeaturesAddress() {
        val tags = mapOf("addr:housenumber" to "155", "addr:street" to "New Bern Street", "addr:city" to "Charlotte", "addr:postcode" to "28203")
        assertEquals("155 New Bern Street, Charlotte 28203", AddressTags.summary(tags))
        assertEquals("Charlotte", AddressTags.summary(mapOf("addr:city" to "Charlotte")))
    }

    @Test fun offersOnlySuggestionsWithAStreet() {
        assertFalse(AddressTags.isSuggestion(Address(locality = "Charlotte")))
        assertTrue(AddressTags.isSuggestion(Address(street1 = "155 New Bern Street")))
    }
}

class TagUpgradesTest {
    @Test fun hidesAnUpgradeWithNoChanges() {
        assertNull(TagUpgrades.shown(TagUpgrade(emptyList()), emptySet()))
    }

    @Test fun hidesAnIgnoredUpgradeUntilItsChangesDiffer() {
        val upgrade = TagUpgrade(listOf(TagChange("amenity", "fast_food", "cafe")))
        val ignored = setOf(TagUpgrades.signature(upgrade))
        assertNull(TagUpgrades.shown(upgrade, ignored))
        val changed = TagUpgrade(upgrade.changes + TagChange("cuisine", null, "coffee_shop"))
        assertEquals(changed, TagUpgrades.shown(changed, ignored))
    }

    @Test fun declinesAChainAlongsideEarlierOnes() {
        assertEquals("Q37158", TagUpgrades.declining("Q37158", emptyMap()))
        assertEquals("Q1;Q37158", TagUpgrades.declining("Q37158", mapOf("not:brand:wikidata" to "Q1")))
    }

    @Test fun decodesTheServersUpgrade() {
        val json = """{"changes":[{"key":"brand","from":null,"to":"Starbucks"}],"brand":{"id":"starbucks-1","name":"Starbucks","kv":"amenity/cafe","tags":{"brand":"Starbucks"},"wikidata":"Q37158","logoUrl":null,"countries":[],"reach":1}}"""
        val upgrade = Json { ignoreUnknownKeys = true }.decodeFromString(TagUpgrade.serializer(), json)
        assertEquals(listOf(TagChange("brand", null, "Starbucks")), upgrade.changes)
        assertEquals("Q37158", upgrade.brand?.wikidata)
    }
}
