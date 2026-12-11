import Foundation
@testable import Parchment
@testable import ParchmentKit
import Testing

/// The web's `external-map-links.test.ts`, with the apps' Apple Maps link.
struct ExternalMapLinksTests {
    private let nyc = Coordinates(lat: 40.7128, lng: -74.006)

    @Test func everyServiceGivesAnAbsoluteURLCarryingBothCoordinates() throws {
        for service in ExternalMapService.allCases {
            let url = try #require(ExternalMapLinks.url(service, at: nyc, zoom: 14.6)).absoluteString
            #expect(url.hasPrefix("https://"))
            #expect(url.contains("40.7128") && url.contains("-74.006"))
        }
    }

    @Test func ordersCoordinatesPerEachServicesConvention() {
        #expect(ExternalMapLinks.url(.google, at: nyc, zoom: 14)?.absoluteString.contains("@40.7128,-74.006") == true)
        #expect(ExternalMapLinks.url(.osm, at: nyc, zoom: 14)?.absoluteString.contains("/40.7128/-74.006") == true)
        #expect(ExternalMapLinks.url(.yandex, at: nyc, zoom: 14)?.absoluteString.contains("ll=-74.006%2C40.7128") == true)
        #expect(ExternalMapLinks.url(.twoGis, at: nyc, zoom: 14)?.absoluteString.contains("m=-74.006%2C40.7128") == true)
    }

    @Test func roundsZoomUpOnlyWhereTheServiceTakesAnInteger() {
        #expect(ExternalMapLinks.url(.osm, at: nyc, zoom: 14.2)?.absoluteString.contains("map=15/") == true)
        #expect(ExternalMapLinks.url(.yandex, at: nyc, zoom: 14.2)?.absoluteString.contains("z=15") == true)
        #expect(ExternalMapLinks.url(.google, at: nyc, zoom: 14.2)?.absoluteString.contains(",14.2z") == true)
        #expect(ExternalMapLinks.url(.google, at: nyc, zoom: 14)?.absoluteString.contains(",14z") == true)
    }

    @Test func opensAppleMapsAtThePointRatherThanItsEmbedPage() {
        #expect(ExternalMapLinks.url(.apple, at: nyc, zoom: 14)?.absoluteString == "https://maps.apple.com/?ll=40.7128,-74.006&z=14")
    }

    @Test func opensTheEditorsAtBuildingZoom() {
        for editor in MapEditor.allCases {
            let url = ExternalMapLinks.editorURL(editor, at: nyc)?.absoluteString ?? ""
            #expect(url.contains("map=18/40.7128/-74.006"))
        }
    }
}

struct ContextMenuItemsTests {
    private let point = Coordinates(lat: 35.2271, lng: -80.8431)

    private func spot(name: String? = nil, address: String? = nil, geocoding: Bool = false, words: String? = nil) -> ContextMenuSpot {
        ContextMenuSpot(point: point, name: name, address: address, isGeocoding: geocoding, what3words: words)
    }

    @Test func showsAPlaceholderWhileGeocodingThenTheNameElseTheAddressElseNothing() {
        #expect(ContextMenuItems.sections(spot(geocoding: true), multistop: false)[0] == [.loading, .coordinates("35.22710, -80.84310")])
        #expect(ContextMenuItems.sections(spot(name: "Stoke", address: "100 W Trade St"), multistop: false)[0].first == .place("Stoke"))
        #expect(ContextMenuItems.sections(spot(address: "100 W Trade St"), multistop: false)[0].first == .place("100 W Trade St"))
        #expect(ContextMenuItems.sections(spot(), multistop: false)[0] == [.coordinates("35.22710, -80.84310")])
    }

    @Test func swapsTheDirectionsRowsForAddStopOnAMultistopTrip() {
        #expect(ContextMenuItems.sections(spot(), multistop: false)[1] == [.planRouteFrom, .directionsHere, .addNote, .measure(adding: false)])
        #expect(ContextMenuItems.sections(spot(), multistop: true)[1] == [.addStop, .addNote, .measure(adding: false)])
        #expect(ContextMenuItems.sections(spot(), multistop: false, measuring: true)[1].last == .measure(adding: true))
        #expect(ContextMenuItems.isMultistop(stops: 3, filled: 0))
        #expect(ContextMenuItems.isMultistop(stops: 2, filled: 2))
        #expect(!ContextMenuItems.isMultistop(stops: 2, filled: 1))
    }

    @Test func copiesReadableValuesFirstAndTheCoordinatesAtFullPrecision() {
        let copies = ContextMenuItems.copies(spot(name: "Stoke", address: "100 W Trade St", words: "///haven.shelf.dent"))
        #expect(copies.map(\.kind) == [.name, .address, .coordinates, .plusCode, .what3words])
        #expect(copies[2].label == "35.22710, -80.84310")
        #expect(copies[2].value == "35.2271, -80.8431")
        #expect(copies[3].value == OpenLocationCode.encode(latitude: point.lat, longitude: point.lng))
    }

    @Test func leavesOutAnAddressThatRepeatsTheNameAndWordsNotYetFound() {
        #expect(ContextMenuItems.copies(spot(name: "Stoke", address: "Stoke")).map(\.kind) == [.name, .coordinates, .plusCode])
    }

    @Test func offersEveryServiceAndBothWebEditorsButNoJOSM() {
        let last = ContextMenuItems.sections(spot(), multistop: false)[2]
        #expect(last[1] == .viewIn(ExternalMapService.allCases))
        #expect(last[2] == .edit([.id, .rapid]))
    }
}
