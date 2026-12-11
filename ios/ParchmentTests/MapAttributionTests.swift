@testable import ParchmentKit
import Testing

struct MapAttributionTests {
    @Test func keepsLinkedProvidersOnceInSourceOrder() {
        let short = MapAttribution.short([
            #"<a href="https://www.openstreetmap.org/copyright">&copy; OpenStreetMap</a> <a href="https://www.maptiler.com/copyright/">&copy; MapTiler</a>"#,
            "Natural Earth, RESOLVE Ecoregions 2017 (CC BY 4.0)",
            #"<a href="https://mapterhorn.com/attribution">© Mapterhorn</a>"#,
            #"<a href="https://www.openstreetmap.org/copyright">© OpenStreetMap contributors</a>"#,
        ])
        #expect(short == "© OpenStreetMap / MapTiler / Mapterhorn")
    }

    @Test func alwaysCreditsOpenStreetMap() {
        #expect(MapAttribution.short([]) == "© OpenStreetMap")
        #expect(MapAttribution.short([#"<a href="x">© MapTiler</a> <a href="y">Improve this map</a>"#]) == "© OpenStreetMap / MapTiler")
        #expect(MapAttribution.short(styleJSON: "not json") == MapAttribution.fallback)
    }

    @Test func readsAStyle() {
        let style = #"{"sources":{"b":{"attribution":"<a href=\"m\">© Mapterhorn</a>"},"a":{"attribution":"<a href=\"t\">&copy; MapTiler</a> <a href=\"o\">© OpenStreetMap</a>"},"c":{}}}"#
        #expect(MapAttribution.short(styleJSON: style) == "© OpenStreetMap / Mapterhorn / MapTiler")
    }
}
