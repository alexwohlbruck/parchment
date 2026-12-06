import Foundation

/// The sun's (or the night's) shadow and the style light that matches it, from the web's `building-shade.ts`.
nonisolated enum BuildingShade {
    private static let rad = Double.pi / 180
    /// Below this the sun casts nothing worth drawing.
    private static let minSunAltitude = 4 * rad
    /// The longest shadow, as a multiple of building height.
    private static let maxShadowLength = 2.2
    /// How near the horizon the shading light may fall, as a polar angle.
    private static let maxLightPolar = 58.0
    private static let night = (moonMin: 0.25, moonFull: 0.5, sky: 0.3, moonAltitude: 10 * rad, skyAltitude: 62 * rad, skyAzimuth: 300 * rad)

    struct Shadow: Equatable {
        /// The ground-plane direction the shadow falls, east and north.
        var offset: (x: Double, y: Double)
        /// Radians above the horizon.
        var altitude: Double
        var heightScale: Double
        /// 0 with the sun down, easing in as it clears the horizon.
        var daylight: Double
        /// How dark against the sun's at noon, 0 to 1.
        var strength = 1.0

        static func == (a: Shadow, b: Shadow) -> Bool {
            a.offset == b.offset && a.altitude == b.altitude && a.heightScale == b.heightScale
                && a.daylight == b.daylight && a.strength == b.strength
        }
    }

    private static func shadow(azimuth: Double, altitude: Double, daylight: Double, strength: Double) -> Shadow {
        Shadow(offset: (-sin(azimuth), -cos(azimuth)), altitude: altitude,
               heightScale: min(1 / tan(max(altitude, minSunAltitude)), maxShadowLength), daylight: daylight, strength: strength)
    }

    /// `sunShadow`. `sun` replaces the computed position, as the web's `setSunOverride` does.
    static func sunShadow(_ date: Date, lat: Double, lng: Double, sun: (azimuth: Double, altitude: Double)? = nil) -> Shadow {
        let position = sun ?? SunPosition.position(date, lat: lat, lng: lng)
        let daylight = min(max((position.altitude - minSunAltitude) / (6 * rad), 0), 1)
        return shadow(azimuth: position.azimuth, altitude: position.altitude, daylight: daylight, strength: 1)
    }

    /// `nightShadow`: the moon when it is well up, the sky's glow otherwise.
    static func nightShadow(_ date: Date, lat: Double, lng: Double) -> Shadow {
        let moon = MoonPosition.position(date, lat: lat, lng: lng)
        if moon.altitude > night.moonAltitude {
            let strength = night.moonMin + (night.moonFull - night.moonMin) * MoonPosition.illumination(date)
            return shadow(azimuth: moon.azimuth + .pi, altitude: moon.altitude, daylight: 0, strength: strength)
        }
        return shadow(azimuth: night.skyAzimuth, altitude: night.skyAltitude, daylight: 0, strength: night.sky)
    }

    /// `castShadow`: the sun's by day and through twilight, the night's light once it is down.
    static func castShadow(_ date: Date, lat: Double, lng: Double, sun: (azimuth: Double, altitude: Double)? = nil) -> Shadow {
        var shadow = sunShadow(date, lat: lat, lng: lng, sun: sun)
        if shadow.daylight >= 1 { return shadow }
        let night = nightShadow(date, lat: lat, lng: lng)
        guard shadow.daylight > 0 else { return night }
        shadow.strength = max(shadow.daylight, night.strength)
        return shadow
    }

    /// The style light for a shadow: anchored to the map, from where the sun is.
    struct Light: Equatable {
        var radial = 1.2
        /// Degrees clockwise from north.
        var azimuth: Double
        /// Degrees from overhead.
        var polar: Double
        var intensity: Double
    }

    /// `shadeLight`. The polar angle is held between 12° and 58° so roofs stay the brightest face.
    static func shadeLight(offset: (x: Double, y: Double), altitude: Double?, intensity: Double) -> Light {
        let azimuth = (atan2(-offset.x, -offset.y) * 180 / .pi + 360).truncatingRemainder(dividingBy: 360)
        let polar = altitude.map { min(max(90 - $0 * 180 / .pi, 12), maxLightPolar) } ?? 30
        return Light(azimuth: azimuth, polar: polar, intensity: intensity)
    }
}
