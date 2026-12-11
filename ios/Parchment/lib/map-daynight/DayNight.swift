import Foundation

/// The day and night shading, from the web's `lib/map-daynight`.
nonisolated enum DayNight {
    static let layerId = "daynight-overlay"
    static let sourceId = "daynight"
    static let groupId = "default:group:daynight"
    static let nightLightsAttribution = #"<a href="https://science.nasa.gov/earth/earth-observatory/earth-at-night/maps/" target="_blank">NASA Earth Observatory / Suomi NPP VIIRS (2016)</a>"#
    static let mercatorLatitudeLimit = 85.0511287798066
    static let width = 720
    static let height = 360

    /// `raster-opacity` by zoom. `globe` hands the dark side to a lit globe sky, which the apps don't draw yet.
    static func opacity(globe: Bool) -> [Any] {
        ["interpolate", ["linear"], ["zoom"], 0, globe ? 0 : 1, 4, globe ? 0 : 0.8, 6, 0.7, 8, 0.2, 9, 0]
    }

    /// The colour at an angular distance from the sub-solar point, with alpha from 0 to 1.
    static func color(angularDistance d: Double) -> (r: UInt8, g: UInt8, b: UInt8, a: Double) {
        if d < 87 { return (0, 0, 0, 0) }
        if d < 90 {
            let t = (d - 87) / 3
            return (255, 120, 40, t * 0.06)
        }
        if d < 96 {
            let t = (d - 90) / 6
            let r = (255 * (1 - t * t) + 10 * t * t).rounded()
            let g = (100 * (1 - t * t) + 10 * t * t).rounded()
            let b = (40 * (1 - t) + 50 * t).rounded()
            return (UInt8(r), UInt8(g), UInt8(b), 0.06 + t * 0.24)
        }
        if d < 108 {
            let t = (d - 96) / 12
            return (8, 8, UInt8((40 - 15 * t).rounded()), 0.3 + t * 0.15)
        }
        return (5, 5, 20, 0.45)
    }

    /// Straight-alpha RGBA rows in Web Mercator, top row at the northern limit.
    static func render(width: Int = width, height: Int = height, date: Date) -> [UInt8] {
        let rad = Double.pi / 180
        let sun = SunPosition.subSolarPoint(date)
        let sinSunLat = sin(sun.lat * rad)
        let cosSunLat = cos(sun.lat * rad)
        let sunLng = sun.lng * rad
        var data = [UInt8](repeating: 0, count: width * height * 4)

        for y in 0..<height {
            let lat = atan(sinh(Double.pi * (1 - 2 * Double(y) / Double(height))))
            let sinLat = sin(lat)
            let cosLat = cos(lat)
            for x in 0..<width {
                let lng = (Double(x) / Double(width) - 0.5) * 360 * rad
                let cosD = sinSunLat * sinLat + cosSunLat * cosLat * cos(lng - sunLng)
                let d = acos(max(-1, min(1, cosD))) / rad
                let pixel = color(angularDistance: d)
                let i = (y * width + x) * 4
                data[i] = pixel.r
                data[i + 1] = pixel.g
                data[i + 2] = pixel.b
                data[i + 3] = UInt8((pixel.a * 255).rounded())
            }
        }
        return data
    }
}
