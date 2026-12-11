import Foundation
@testable import Parchment
import Testing

private func field(_ id: String, key: String? = nil, type: String = "text", label: String? = nil, primary: Bool = true) -> FieldDefinition {
    FieldDefinition(id: id, key: key, type: type, label: label, primary: primary)
}

struct NoteTilesTests {
    @Test func listsEveryHalfDegreeTileABboxOverlaps() {
        let bbox = NoteTiles.Bbox(west: -74.1, south: 40.1, east: -73.9, north: 40.6)
        #expect(NoteTiles.tiles(for: bbox) == ["-149:80", "-149:81", "-148:80", "-148:81"])
    }

    @Test func returnsATilesBounds() {
        #expect(NoteTiles.bbox(ofTile: "-149:80") == NoteTiles.Bbox(west: -74.5, south: 40, east: -74, north: 40.5))
    }

    @Test func writesTheBboxAsTheApiTakesIt() {
        #expect(NoteTiles.string(NoteTiles.Bbox(west: -74.1, south: 40, east: -73.9, north: 40.2)) == "-74.1,40,-73.9,40.2")
    }
}

struct NotesCacheTests {
    private func note(_ id: Int, created: String, lat: Double = 0, lng: Double = 0) -> OsmNote {
        OsmNote(id: id, lat: lat, lng: lng, status: .open, comments: [], createdAt: created)
    }

    @Test func fetchesOnlyTilesNotSeenInADay() {
        let now = Date(timeIntervalSince1970: 1_000_000)
        var cache = NotesCache()
        let bbox = NoteTiles.Bbox(west: 0.1, south: 0.1, east: 0.9, north: 0.4)
        cache.markLoaded(["0:0"], at: now.addingTimeInterval(-NotesCache.ttl - 1))
        cache.markLoaded(["1:0"], at: now)
        #expect(cache.unloadedTiles(in: bbox, at: now) == ["0:0"])
    }

    @Test func keepsTheNewestFiveHundred() {
        var cache = NotesCache()
        let notes = (0..<501).map { note($0, created: String(format: "2026-01-01 00:%02d:%02d UTC", $0 / 60, $0 % 60)) }
        cache.merge(notes, at: .now)
        #expect(cache.notes.count == NotesCache.maxNotes)
        #expect(cache.notes[0] == nil)
        #expect(cache.notes[500] != nil)
    }

    @Test func returnsOnlyNotesInsideTheBox() {
        var cache = NotesCache()
        cache.merge([note(1, created: "a", lat: 35.2, lng: -80.8), note(2, created: "b", lat: 40, lng: -74)], at: .now)
        #expect(cache.notes(in: NoteTiles.Bbox(west: -81, south: 35, east: -80, north: 36)).map(\.id) == [1])
    }
}

struct NoteCommentTests {
    @Test func aWordlessResolveIsACaption() {
        #expect(OsmNoteComment(date: "", action: "closed").isBareAction)
        #expect(!OsmNoteComment(date: "", action: "closed", text: "on the map").isBareAction)
        #expect(!OsmNoteComment(date: "", action: "commented").isBareAction)
    }

    @Test func readsOsmDates() {
        #expect(OsmNoteComment.parse("2026-12-08 16:30:18 UTC") == Date(timeIntervalSince1970: 1_796_747_418))
    }
}

struct FieldGroupsTests {
    @Test func sortsFieldsByWhatTheyDescribe() {
        #expect(FieldGroups.section(for: field("name")) == .basics)
        #expect(FieldGroups.section(for: field("outdoor_seating", type: "check")) == .features)
        #expect(FieldGroups.section(for: field("opening_hours")) == .hours)
        #expect(FieldGroups.section(for: field("address", type: "address")) == .address)
        #expect(FieldGroups.section(for: field("phone")) == .contact)
        #expect(FieldGroups.section(for: field("fhrs", primary: false)) == .more)
    }

    private let dependent = [
        field("internet_access", type: "combo"),
        field("internet_access/fee", key: "internet_access:fee", type: "combo"),
        field("drive_through", type: "check"),
        field("opening_hours/drive_through", key: "opening_hours:drive_through", type: "combo"),
    ]

    @Test func hidesADependentFieldUntilItsDependencySaysItApplies() {
        let fee = dependent[1]
        #expect(!FieldGroups.isVisible(fee, in: dependent, tags: [:]))
        #expect(FieldGroups.isVisible(fee, in: dependent, tags: ["internet_access": "wlan"]))
        #expect(!FieldGroups.isVisible(fee, in: dependent, tags: ["internet_access": "no"]))
        #expect(FieldGroups.isVisible(fee, in: dependent, tags: ["internet_access:fee": "no"]))
        #expect(FieldGroups.isVisible(dependent[0], in: dependent, tags: [:]))
    }

    @Test func followsDependenciesTheIdDoesNotImply() {
        let hours = dependent[3]
        #expect(!FieldGroups.isVisible(hours, in: dependent, tags: ["opening_hours": "24/7"]))
        #expect(FieldGroups.isVisible(hours, in: dependent, tags: ["drive_through": "yes"]))
    }

    @Test func groupsInAFixedOrderOnceEach() {
        let sections = FieldGroups.group([field("phone"), field("name"), field("outdoor_seating", type: "check"), field("name")], tags: ["name": "Taco Bell"])
        #expect(sections.map(\.id) == [.basics, .features, .contact])
        #expect(sections[0].fields.count == 1)
        #expect(sections[0].filled == 1)
    }

    @Test func findsValuesAcrossAddressAndPrefixedKeys() {
        #expect(FieldGroups.hasValue(field("address", key: "addr", type: "address"), tags: ["addr:city": "Charlotte"]))
        #expect(FieldGroups.hasValue(field("payment_multi", key: "payment", type: "multiCombo"), tags: ["payment:cash": "yes"]))
    }

    @Test func previewsSayWhatASectionHolds() {
        let features = FieldGroups.Section(id: .features, fields: [field("outdoor_seating", type: "check", label: "Outdoor Seating"),
                                                                 field("drive_through", type: "check", label: "Drive-Thru")], filled: 0)
        #expect(FieldGroups.preview(features, tags: ["outdoor_seating": "yes", "drive_through": "no"]) == "Outdoor Seating")
        let address = FieldGroups.Section(id: .address, fields: [], filled: 0)
        #expect(FieldGroups.preview(address, tags: ["addr:housenumber": "155", "addr:street": "New Bern Street", "addr:city": "Charlotte"])
            == "155 New Bern Street, Charlotte")
        let more = FieldGroups.Section(id: .more, fields: [field("brand", label: "Brand"), field("takeaway", label: "Takeaway"),
                                                         field("fhrs", key: "fhrs:id", label: "FHRS ID")], filled: 0)
        #expect(FieldGroups.preview(more, tags: ["brand": "Taco Bell", "takeaway": "yes"]) == "Brand, Takeaway")
        #expect(FieldGroups.preview(FieldGroups.Section(id: .contact, fields: [], filled: 0), tags: [:]) == "")
    }
}

struct FieldWidgetTests {
    @Test func picksTheWebsControlForEachType() {
        #expect(FieldWidget(field("opening_hours", type: "combo")) == .hours)
        #expect(FieldWidget(FieldDefinition(id: "x", type: "combo", options: ["a": "A"])) == .combo)
        #expect(FieldWidget(field("x", type: "combo")) == .text)
        #expect(FieldWidget(field("cuisine", type: "semiCombo")) == .multi)
        #expect(FieldWidget(field("payment", type: "multiCombo")) == .multiPrefix)
        #expect(FieldWidget(field("capacity", type: "number")) == .number)
        #expect(FieldWidget(field("phone", type: "tel")) == .tel)
        #expect(FieldWidget(field("name", type: "localized")) == .text)
    }

    @Test func writesBackToTheKeyAlreadyHoldingTheValue() {
        let phone = FieldDefinition(id: "phone", keys: ["phone", "contact:phone"], type: "tel")
        #expect(FieldWidget.activeKey(phone, tags: ["contact:phone": "1"]) == "contact:phone")
        #expect(FieldWidget.activeKey(phone, tags: [:]) == "phone")
    }

    @Test func multiCombosWriteOneKeyPerOption() {
        let payment = field("payment_multi", key: "payment:", type: "multiCombo")
        let tags = ["payment:cash": "yes", "payment:cards": "yes", "payment:coins": "no"]
        #expect(FieldWidget.prefixValues(payment, tags: tags) == ["cards", "cash"])
        let writes = FieldWidget.prefixWrites(payment, tags: tags, values: ["cash", "visa"])
        #expect(writes.map(\.0) == ["payment:cards", "payment:cash", "payment:visa"])
        #expect(writes.map(\.1) == [nil, "yes", "yes"])
    }

    @Test func checksCycleThroughThreeStates() {
        #expect(FieldWidget.nextCheck(nil) == "yes")
        #expect(FieldWidget.nextCheck("yes") == "no")
        #expect(FieldWidget.nextCheck("no") == nil)
        #expect(FieldWidget.multiValues("a; b;;c") == ["a", "b", "c"])
    }
}

struct TagEditsTests {
    private let address = ["addr:housenumber": "204", "addr:street": "West 55th Street", "addr:postcode": "10019"]

    private func preset(_ id: String, _ tags: [String: String], add: [String: String]? = nil) -> PresetSummary {
        PresetSummary(id: id, name: id, tags: tags, addTags: add)
    }

    @Test func addsATypeToABareAddress() {
        let result = TagEdits.retag(address, from: preset("address", ["addr:*": "*"]), to: preset("amenity/cafe", ["amenity": "cafe"]))
        #expect(result == address.merging(["amenity": "cafe"]) { a, _ in a })
    }

    @Test func swapsTheTypeAndItsAddTags() {
        let result = TagEdits.retag(["amenity": "fuel", "fuel": "yes", "compressed_air": "yes"],
                                    from: preset("amenity/fuel", ["amenity": "fuel"], add: ["amenity": "fuel", "fuel": "yes"]),
                                    to: preset("shop/convenience", ["shop": "convenience"], add: ["shop": "convenience", "opening_hours": "24/7"]))
        #expect(result == ["compressed_air": "yes", "shop": "convenience", "opening_hours": "24/7"])
    }

    @Test func keepsChangedTagsSkipsWildcardsAndDropsTheChain() {
        #expect(TagEdits.retag(["building": "retail"], from: preset("building", ["building": "yes"]), to: preset("shop/clothes", ["shop": "clothes"]))
            == ["building": "retail", "shop": "clothes"])
        #expect(TagEdits.retag(["building": "yes"], from: preset("building", ["building": "*"]),
                               to: preset("craft/brewery", ["shop": "*", "craft": "brewery"])) == ["building": "yes", "craft": "brewery"])
        let chase = ["amenity": "bank", "name": "Chase", "brand": "Chase", "brand:wikidata": "Q524629"]
        #expect(TagEdits.retag(chase, from: preset("amenity/bank", ["amenity": "bank"]), to: preset("amenity/cafe", ["amenity": "cafe"]))
            == ["name": "Chase", "amenity": "cafe"])
    }

    @Test func closingKeepsThePremisesAndMovesTheBusinessUnderDisused() {
        let tags = [
            "amenity": "restaurant", "cuisine": "american", "name": "Tom's Coney Island", "brand": "Toms", "brand:wikidata": "Q1",
            "opening_hours": "Mo-Su 07:00-22:00", "phone": "+1 555 0100", "building": "retail", "building:levels": "1",
            "addr:housenumber": "12", "addr:street": "Main Street", "level": "0", "wheelchair": "yes",
        ]
        #expect(TagEdits.markClosed(tags, checkDate: "2026-12-02") == [
            "disused:amenity": "restaurant", "old_name": "Tom's Coney Island", "building": "retail", "building:levels": "1",
            "addr:housenumber": "12", "addr:street": "Main Street", "level": "0", "check_date": "2026-12-02",
        ])
        #expect(TagEdits.markClosed(["shop": "books", "name": "B", "old_name": "A"], checkDate: "x")["old_name"] == "A;B")
        #expect(TagEdits.markClosed(["shop": "books", "name": "A", "old_name": "A"], checkDate: "x")["old_name"] == "A")
        #expect(TagEdits.markClosed(["shop": "books"], checkDate: "x")["old_name"] == nil)
    }

    @Test func onlyBusinessesClose() {
        #expect(TagEdits.isBusiness(["shop": "bakery"]))
        #expect(!TagEdits.isBusiness(["building": "yes"]))
        #expect(!TagEdits.isBusiness(["disused:shop": "bakery"]))
    }

    @Test func diffListsRemovedAddedAndChangedTags() {
        #expect(TagEdits.diff(["a": "1", "b": "2", "c": "3"], ["b": "2", "c": "4", "d": "5"]) == [
            TagChange(key: "a", from: "1", to: nil), TagChange(key: "c", from: "3", to: "4"), TagChange(key: "d", from: nil, to: "5"),
        ])
    }
}
