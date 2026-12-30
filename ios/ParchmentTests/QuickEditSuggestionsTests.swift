import Foundation
@testable import Parchment
import ParchmentKit
import Testing

/// `address-tags.test.ts`.
struct AddressTagsTests {
    @Test func splitsAHouseNumberFromTheStreet() {
        let split = AddressTags.splitStreetLine("155 New Bern Street")
        #expect(split.housenumber == "155")
        #expect(split.street == "New Bern Street")
    }

    @Test func keepsSuffixedAndRangedNumbersWithTheHouseNumber() {
        #expect(AddressTags.splitStreetLine("12a Baker Street").housenumber == "12a")
        #expect(AddressTags.splitStreetLine("10-12 High Street").housenumber == "10-12")
    }

    @Test func treatsAStreetWithNoLeadingNumberAsAllStreet() {
        let split = AddressTags.splitStreetLine("Unter den Linden")
        #expect(split.housenumber == nil)
        #expect(split.street == "Unter den Linden")
    }

    @Test func returnsNothingForAnEmptyLine() {
        let split = AddressTags.splitStreetLine(nil)
        #expect(split.housenumber == nil && split.street == nil)
    }

    @Test func mapsAGeocoderAddressOntoAddrTags() {
        let address = Address(street1: "155 New Bern Street", locality: "Charlotte", region: "NC", postalCode: "28203", countryCode: "us")
        #expect(AddressTags.tags(address) == [
            "addr:housenumber": "155",
            "addr:street": "New Bern Street",
            "addr:city": "Charlotte",
            "addr:state": "NC",
            "addr:postcode": "28203",
            "addr:country": "US",
        ])
    }

    @Test func omitsPartsTheGeocoderDidNotProvide() {
        #expect(AddressTags.tags(Address(locality: "Charlotte")) == ["addr:city": "Charlotte"])
    }

    @Test func keepsTheSecondStreetLineAsTheUnit() {
        #expect(AddressTags.tags(Address(street1: "1220 South Tryon Street", street2: "Suite 110")) == [
            "addr:housenumber": "1220", "addr:street": "South Tryon Street", "addr:unit": "Suite 110",
        ])
    }

    @Test func prefersTheProviderFormattedLine() {
        #expect(AddressTags.line(Address(formatted: "155 New Bern St, Charlotte")) == "155 New Bern St, Charlotte")
    }

    @Test func composesALineWhenTheProviderOmitsOne() {
        let address = Address(street1: "155 New Bern Street", locality: "Charlotte", postalCode: "28209")
        #expect(AddressTags.line(address) == "155 New Bern Street, Charlotte, 28209")
    }

    @Test func summarisesTheFeaturesAddress() {
        let tags = ["addr:housenumber": "155", "addr:street": "New Bern Street", "addr:city": "Charlotte", "addr:postcode": "28203"]
        #expect(AddressTags.summary(tags) == "155 New Bern Street, Charlotte 28203")
        #expect(AddressTags.summary(["addr:city": "Charlotte"]) == "Charlotte")
    }

    @Test func offersOnlySuggestionsWithAStreet() {
        #expect(!AddressTags.isSuggestion(Address(locality: "Charlotte")))
        #expect(AddressTags.isSuggestion(Address(street1: "155 New Bern Street")))
    }
}

struct TagUpgradesTests {
    private let brand = NsiBrand(id: "starbucks-1", name: "Starbucks", tags: [:], wikidata: "Q37158", logoUrl: nil)

    @Test func hidesAnUpgradeWithNoChanges() {
        #expect(TagUpgrades.shown(TagUpgrade(changes: [], brand: brand), ignored: []) == nil)
    }

    @Test func hidesAnIgnoredUpgradeUntilItsChangesDiffer() {
        let upgrade = TagUpgrade(changes: [TagChange(key: "amenity", from: "fast_food", to: "cafe")], brand: nil)
        let ignored: Set = [TagUpgrades.signature(upgrade)]
        #expect(TagUpgrades.shown(upgrade, ignored: ignored) == nil)
        let changed = TagUpgrade(changes: upgrade.changes + [TagChange(key: "cuisine", from: nil, to: "coffee_shop")], brand: nil)
        #expect(TagUpgrades.shown(changed, ignored: ignored) == changed)
    }

    @Test func declinesAChainAlongsideEarlierOnes() {
        #expect(TagUpgrades.declining("Q37158", tags: [:]) == "Q37158")
        #expect(TagUpgrades.declining("Q37158", tags: ["not:brand:wikidata": "Q1"]) == "Q1;Q37158")
    }

    @Test func decodesTheServersUpgrade() throws {
        let json = #"{"changes":[{"key":"brand","from":null,"to":"Starbucks"}],"brand":{"id":"starbucks-1","name":"Starbucks","kv":"amenity/cafe","tags":{"brand":"Starbucks"},"wikidata":"Q37158","logoUrl":null,"countries":[],"reach":1}}"#
        let upgrade = try JSONDecoder().decode(TagUpgrade.self, from: Data(json.utf8))
        #expect(upgrade.changes == [TagChange(key: "brand", from: nil, to: "Starbucks")])
        #expect(upgrade.brand?.wikidata == "Q37158")
    }
}
