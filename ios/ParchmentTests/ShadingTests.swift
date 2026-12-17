import Foundation
import Testing
@testable import Parchment
import ParchmentKit

/// The web's `building-shade.test.ts` and `shadow-mode.test.ts`, and the shading controls.
struct BuildingShadeTests {
    private let rad = Double.pi / 180

    @Test func southEastSunThrowsShadowsNorthWest() {
        let shadow = BuildingShade.sunShadow(.now, lat: 40.7, lng: -74, sun: (135 * rad, 30 * rad))
        #expect(shadow.offset.x < 0)
        #expect(shadow.offset.y > 0)
    }

    @Test func mapLightComesFromTheSun() {
        for azimuth in [45.0, 135, 225, 315] {
            let shadow = BuildingShade.sunShadow(.now, lat: 40.7, lng: -74, sun: (azimuth * rad, 30 * rad))
            let light = BuildingShade.shadeLight(offset: shadow.offset, altitude: shadow.altitude, intensity: 0.1)
            #expect(abs(light.azimuth - azimuth) < 0.0001)
            #expect(abs(light.polar - 58) < 0.0001)
        }
        #expect(BuildingShade.shadeLight(offset: (0.6, -0.6), altitude: 80 * rad, intensity: 0.1).polar == 12)
        #expect(BuildingShade.shadeLight(offset: (0.6, -0.6), altitude: nil, intensity: 0.1).polar == 30)
    }

    @Test func fullStrengthByDay() {
        #expect(BuildingShade.castShadow(.now, lat: 40.7, lng: -74, sun: (135 * rad, 40 * rad)).strength == 1)
    }

    @Test func softerAtNight() {
        let shadow = BuildingShade.castShadow(.now, lat: 40.7, lng: -74, sun: (135 * rad, -20 * rad))
        #expect(shadow.strength > 0 && shadow.strength < 1)
        #expect(shadow.altitude > 0)
    }

    @Test func fallsAwayFromTheMoon() {
        let start = Date(timeIntervalSince1970: 1_767_225_600) // 2026-01-01T00:00Z
        var date = start
        for hour in 0..<(24 * 30) where MoonPosition.position(date, lat: 40.7, lng: -74).altitude < 30 * rad {
            date = start.addingTimeInterval(Double(hour) * 3600)
        }
        let moon = MoonPosition.position(date, lat: 40.7, lng: -74)
        let shadow = BuildingShade.nightShadow(date, lat: 40.7, lng: -74)
        #expect(abs(shadow.offset.x + sin(moon.azimuth + .pi)) < 0.0001)
        #expect(abs(shadow.offset.y + cos(moon.azimuth + .pi)) < 0.0001)
        #expect(abs(shadow.altitude - moon.altitude) < 0.0001)
    }

    /// SunCalc's own values for this moment, from the web's `suncalc` package.
    @Test func moonMatchesSunCalc() {
        let date = Date(timeIntervalSince1970: 1_362_441_600) // 2013-03-05T00:00Z, SunCalc's test date
        let moon = MoonPosition.position(date, lat: 50.5, lng: 30.5)
        #expect(abs(moon.azimuth - -0.9783999522438226) < 1e-9)
        #expect(abs(moon.altitude - 0.014551482243892203) < 1e-9)
        #expect(abs(MoonPosition.illumination(date) - 0.4848068202456373) < 1e-9)
    }
}

struct ShadingControlsTests {
    private let json = """
    {"shading":{"light":{"options":{"edgeWidth":1.9,"shadowAlpha":0.25,"strength":0.26,"sunTint":[1.04,1.01,0.95],
    "facades":{"night":0}},"themes":{"chart":{"sunTint":[1.05,1,0.9]},"charlotte":{}},"styleLightIntensity":0.1},
    "dark":{"options":{"edgeWidth":2.55,"shadowAlpha":0.25,"lightIntensity":0.6},"themes":{},"styleLightIntensity":0.19}},
    "shadowModes":{"off":{"visibility":0},"tilted":{"visibilityPitchRamp":[2,8]},"always":{}}}
    """

    private var shadow: BuildingShade.Shadow {
        BuildingShade.Shadow(offset: (0.3, -0.4), altitude: 0.5, heightScale: 1.5, daylight: 1, strength: 0.5)
    }

    @Test func resolvesAFlavorAndTheme() throws {
        let controls = try ShadingControls.parse(controls: Data(json.utf8))
        let options = try #require(controls.options(flavor: .light, mapStyle: "chart", minZoom: 14, scale: 3, opacity: 1,
                                                    mode: .always, shadow: shadow))
        #expect(options["edgeWidth"] == .number(1.9 * 3))
        #expect(options["minZoom"] == .number(14))
        #expect(options["sunTint"] == .array([.number(1.05), .number(1), .number(0.9)]))
        #expect(options["shadowAlpha"] == .number(0.125))
        #expect(options["shadowOffset"] == .array([.number(0.3), .number(-0.4)]))
        #expect(options["heightScale"] == .number(1.5))
        #expect(options["visibility"] == nil && options["visibilityPitchRamp"] == nil)
        #expect(controls.styleLightIntensity(.dark) == 0.19)
    }

    @Test func overridesReplaceTheTuningBeforeScaling() throws {
        let controls = try ShadingControls.parse(controls: Data(json.utf8))
        let options = try #require(controls.options(flavor: .light, mapStyle: "chart", minZoom: nil, scale: 2, opacity: 1, mode: .always,
                                                    shadow: shadow, overrides: ["edgeWidth": .number(1), "shadowAlpha": .number(0.5), "enabled": .bool(false)]))
        #expect(options["edgeWidth"] == .number(2))
        #expect(options["shadowAlpha"] == .number(0.25))
        #expect(options["enabled"] == .bool(false))
        #expect(controls.tuning(flavor: .light, mapStyle: "chart")?["strength"] == .number(0.26))
    }

    @Test func mapsEachShadowMode() throws {
        let controls = try ShadingControls.parse(controls: Data(json.utf8))
        func options(_ mode: ShadowMode) -> [String: JSONValue]? {
            controls.options(flavor: .dark, mapStyle: "charlotte", minZoom: nil, scale: 1, opacity: 1, mode: mode, shadow: shadow)
        }
        #expect(options(.off)?["visibility"] == .number(0))
        #expect(options(.tilted)?["visibilityPitchRamp"] == .array([.number(2), .number(8)]))
        #expect(options(.always)?["visibility"] == nil)
        #expect(options(.always)?["lightIntensity"] == .number(0.6))
    }

    @Test func shadowsDefaultToAlways() {
        let defaults = UserDefaults(suiteName: "shading-tests")!
        defaults.removePersistentDomain(forName: "shading-tests")
        #expect(MapSettingsStore(defaults: defaults).shadows == .always)
        defaults.set("tilted", forKey: "map-shadows")
        #expect(MapSettingsStore(defaults: defaults).shadows == .tilted)
    }
}
