import Foundation
@testable import Parchment
@testable import ParchmentKit
import Testing

private let exportDirectory = URL(filePath: #filePath).deletingLastPathComponent().appending(path: "../../web/public/styles/v1")

private func exportedManifest() throws -> StyleManifest? {
    guard let data = try? Data(contentsOf: exportDirectory.appending(path: StyleManifest.fileName)) else { return nil }
    return try StyleManifest.parse(data)
}

struct IsolatedCollisionTests {
    @Test func readsTheLayersFromControls() throws {
        let controls = Data(#"{ "isolatedCollisionLayers": ["POI dots"], "terrain3d": {} }"#.utf8)
        #expect(try IsolatedCollision.layers(controls: controls) == ["POI dots"])
    }

    @Test func noneWhenTheExportPredatesThem() throws {
        #expect(try IsolatedCollision.layers(controls: Data(#"{ "terrain3d": {} }"#.utf8)).isEmpty)
    }

    @Test func theExportIsolatesThePOIDots() throws {
        guard let manifest = try exportedManifest() else { return }
        let name = try #require(manifest.controlsFile)
        let layers = try IsolatedCollision.layers(controls: Data(contentsOf: exportDirectory.appending(path: name)))
        #expect(layers == ["POI dots"])
    }
}

struct SkyFogTests {
    @Test func readsTheFogColour() {
        let style = ##"{ "version": 8, "sky": { "sky-color": "#000", "fog-color": "hsl(0, 0%, 50%)" }, "layers": [] }"##
        #expect(SkyFog.color(style: style) == CSSColor(red: 0.5, green: 0.5, blue: 0.5))
    }

    @Test func noneWithoutASky() {
        #expect(SkyFog.color(style: #"{ "version": 8, "layers": [] }"#) == nil)
        #expect(SkyFog.color(style: #"{ "sky": { "fog-color": ["get", "x"] } }"#) == nil)
    }

    @Test func everyExportedStyleHasAFogColour() throws {
        guard let manifest = try exportedManifest() else { return }
        for (key, name) in manifest.styles {
            let style = try String(contentsOf: exportDirectory.appending(path: name), encoding: .utf8)
            #expect(SkyFog.color(style: style) != nil, "\(key) has no fog colour")
        }
    }
}

struct CSSColorTests {
    @Test func parsesHSLAsTheWebThemesWriteIt() throws {
        let color = try #require(CSSColor("hsl(218, 24%, 17%)"))
        let (r, g, b) = hslToRGB(hue: 218, saturation: 0.24, lightness: 0.17)
        #expect(color == CSSColor(red: r, green: g, blue: b))
    }

    @Test func parsesAlphaAndOtherNotations() {
        #expect(CSSColor("hsla(0, 0%, 100%, 0.5)") == CSSColor(red: 1, green: 1, blue: 1, alpha: 0.5))
        #expect(CSSColor("rgba(255, 0, 51, 50%)") == CSSColor(red: 1, green: 0, blue: 0.2, alpha: 0.5))
        #expect(CSSColor("#f00") == CSSColor(red: 1, green: 0, blue: 0))
        #expect(CSSColor("#00ff0080") == CSSColor(red: 0, green: 1, blue: 0, alpha: 128.0 / 255))
    }

    @Test func rejectsWhatItCannotRead() {
        #expect(CSSColor("transparent") == nil)
        #expect(CSSColor("hsl(1, 2)") == nil)
        #expect(CSSColor("#12345") == nil)
    }
}
