import Foundation
import ParchmentKit

/// Port of `server/src/lib/search/coordinate-query.ts`: a query that is a coordinate pair, map link or plus code.
nonisolated enum CoordinateQuery {
    struct PlusCodeQuery: Equatable {
        var code: String
        var short: Bool
        var locality: String?
    }

    private static let number = #"([-+]?\d{1,3}(?:\.\d+)?)\s*(°)?\s*(?:(\d{1,2}(?:\.\d+)?)\s*'\s*(?:(\d{1,2}(?:\.\d+)?)\s*"\s*)?)?"#
    private static func pair(_ axis: String) -> NSRegularExpression {
        try! NSRegularExpression(pattern: #"^\#(axis)\s*([,;/]?)\s*\#(axis)$"#, options: .caseInsensitive)
    }

    private static let pairs: [(re: NSRegularExpression, letterFirst: Bool?)] = [
        (pair(#"([NSEW])\s*"# + number), true),
        (pair(number + #"\s*([NSEW])"#), false),
        (pair(number), nil),
    ]

    private static let brackets: [Character: Character] = ["(": ")", "[": "]", "{": "}", "<": ">"]
    private static let label = try! NSRegularExpression(pattern: #"\b(?:lat(?:itude)?|lng|lon(?:g(?:itude)?)?)\s*[:=]\s*"#, options: .caseInsensitive)
    private static let olc = "[23456789CFGHJMPQRVWX]"
    private static let plusCode = try! NSRegularExpression(
        pattern: #"^(\#(olc){8}|\#(olc){4}|\#(olc){6})\+(\#(olc){2,3})?(?:[\s,]+(.+))?$"#, options: .caseInsensitive)

    /// `reference` recovers a short plus code; without one, short codes aren't recognised.
    static func parse(_ query: String, reference: Coordinates? = nil) -> Coordinates? {
        if let url = parseMapUrl(query.trimmingCharacters(in: .whitespacesAndNewlines)) { return url }
        if let code = parsePlusCode(query) {
            if !code.short { return PlusCode.decode(code.code).flatMap { validate($0.lat, $0.lng, allowSwap: false) } }
            guard code.locality == nil, let reference else { return nil }
            return PlusCode.recover(code.code, near: reference).flatMap { validate($0.lat, $0.lng, allowSwap: false) }
        }
        var text = normalise(query)
        if text.lowercased().hasPrefix("geo:") {
            text = String(text.dropFirst(4).split(whereSeparator: { $0 == ";" || $0 == "?" }).first ?? "")
        }
        text = stripBrackets(text)
        text = label.stringByReplacingMatches(in: text, range: NSRange(text.startIndex..., in: text), withTemplate: "")
        text = text.replacingOccurrences(of: "&", with: ",").trimmingCharacters(in: .whitespaces)
        for (re, letterFirst) in pairs {
            guard let m = re.firstMatch(in: text, range: NSRange(text.startIndex..., in: text)) else { continue }
            let groups = (0..<m.numberOfRanges).map { i -> String? in
                Range(m.range(at: i), in: text).map { String(text[$0]) }
            }
            return fromMatch(groups, letterFirst: letterFirst)
        }
        return nil
    }

    static func parsePlusCode(_ query: String) -> PlusCodeQuery? {
        let text = query.trimmingCharacters(in: .whitespacesAndNewlines)
        guard let m = plusCode.firstMatch(in: text, range: NSRange(text.startIndex..., in: text)) else { return nil }
        let group = { (i: Int) in Range(m.range(at: i), in: text).map { String(text[$0]) } }
        let head = group(1) ?? "", tail = group(2) ?? ""
        let locality = group(3)?.trimmingCharacters(in: .whitespaces)
        if head.count == 8, locality != nil { return nil }
        return PlusCodeQuery(code: "\(head)+\(tail.prefix(2))".uppercased(), short: head.count < 8,
                             locality: locality?.isEmpty == false ? locality : nil)
    }

    private struct Axis {
        var deg: String
        var degSign: String?
        var min: String?
        var sec: String?
        var hemi: Character?
    }

    private static func fromMatch(_ m: [String?], letterFirst: Bool?) -> Coordinates? {
        let width = letterFirst == nil ? 4 : 5
        func axis(_ start: Int) -> Axis? {
            var g = Array(m[start..<start + width])
            var letter: String?
            if let letterFirst { letter = letterFirst ? g.removeFirst() : g.removeLast() }
            guard let deg = g[0] else { return nil }
            return Axis(deg: deg, degSign: g[1], min: g[2], sec: g[3], hemi: letter?.uppercased().first)
        }
        guard let one = axis(1), let two = axis(2 + width) else { return nil }
        let separator = m[1 + width] ?? ""
        let marked = one.hemi != nil || one.degSign != nil || two.degSign != nil || one.min != nil || two.min != nil
        if separator.isEmpty, !marked, !(one.deg.contains(".") && two.deg.contains(".")) { return nil }
        guard let a = toDecimal(one), let b = toDecimal(two) else { return nil }
        guard let hemiA = one.hemi, let hemiB = two.hemi else { return validate(a, b, allowSwap: true) }
        return fromHemispheres(a, hemiA, b, hemiB)
    }

    private static func toDecimal(_ axis: Axis) -> Double? {
        guard let d = Double(axis.deg) else { return nil }
        let m = axis.min.flatMap(Double.init) ?? 0, s = axis.sec.flatMap(Double.init) ?? 0
        if m >= 60 || s >= 60 { return nil }
        if (axis.min != nil || axis.sec != nil) && axis.deg.contains(".") { return nil }
        let magnitude = abs(d) + m / 60 + s / 3600
        let value = d < 0 || axis.deg.hasPrefix("-") ? -magnitude : magnitude
        return (value * 1e7).rounded(.toNearestOrAwayFromZero) / 1e7
    }

    private static func fromHemispheres(_ a: Double, _ hemiA: Character, _ b: Double, _ hemiB: Character) -> Coordinates? {
        if a < 0 || b < 0 { return nil }
        let isLat = { (h: Character) in h == "N" || h == "S" }
        if isLat(hemiA) == isLat(hemiB) { return nil }
        let signed = { (v: Double, h: Character) in h == "S" || h == "W" ? -v : v }
        let (lat, lng) = isLat(hemiA) ? (signed(a, hemiA), signed(b, hemiB)) : (signed(b, hemiB), signed(a, hemiA))
        return validate(lat, lng, allowSwap: false)
    }

    static func validate(_ a: Double, _ b: Double, allowSwap: Bool) -> Coordinates? {
        guard a.isFinite, b.isFinite else { return nil }
        if abs(a) <= 90, abs(b) <= 180 { return Coordinates(lat: a, lng: b) }
        if allowSwap, abs(b) <= 90, abs(a) <= 180 { return Coordinates(lat: b, lng: a) }
        return nil
    }

    private static func normalise(_ query: String) -> String {
        var text = query.trimmingCharacters(in: .whitespacesAndNewlines)
        for dash in ["−", "–", "—"] { text = text.replacingOccurrences(of: dash, with: "-") }
        for degree in ["º", "˚"] { text = text.replacingOccurrences(of: degree, with: "°") }
        text = text.replacingOccurrences(of: "''", with: "\"")
        for prime in ["′", "’", "‘", "`"] { text = text.replacingOccurrences(of: prime, with: "'") }
        for quote in ["″", "“", "”"] { text = text.replacingOccurrences(of: quote, with: "\"") }
        return text
    }

    private static func stripBrackets(_ text: String) -> String {
        var out = text
        while out.count > 1, let first = out.first, let close = brackets[first], out.last == close {
            out = String(out.dropFirst().dropLast()).trimmingCharacters(in: .whitespaces)
        }
        return out
    }

    private static func parseMapUrl(_ text: String) -> Coordinates? {
        guard text.lowercased().hasPrefix("http://") || text.lowercased().hasPrefix("https://") else { return nil }
        let url = text.removingPercentEncoding ?? text
        let num = #"(-?\d{1,3}(?:\.\d+)?)"#
        let patterns = [#"[?&](?:q|ll|query|destination)=\#(num),\s*\#(num)"#, #"@\#(num),\#(num)"#,
                        #"[?&]mlat=\#(num)&mlon=\#(num)"#, #"#map=\d+(?:\.\d+)?/\#(num)/\#(num)"#]
        for pattern in patterns {
            let re = try! NSRegularExpression(pattern: pattern)
            guard let m = re.firstMatch(in: url, range: NSRange(url.startIndex..., in: url)),
                  let a = Range(m.range(at: 1), in: url).flatMap({ Double(url[$0]) }),
                  let b = Range(m.range(at: 2), in: url).flatMap({ Double(url[$0]) })
            else { continue }
            return validate(a, b, allowSwap: false)
        }
        return nil
    }
}

/// Open Location Code decoding, as the `pluscodes` package does for codes of up to 10 digits.
nonisolated enum PlusCode {
    private static let alphabet = Array("23456789CFGHJMPQRVWX")
    private static let resolutions = [20.0, 1.0, 0.05, 0.0025, 0.000125]

    /// The centre of a full code's cell, rounded to 6 places as the package returns it.
    static func decode(_ code: String) -> Coordinates? {
        let digits = code.uppercased().filter { $0 != "+" && $0 != "0" }
        guard digits.count >= 2, digits.count <= 10, digits.count % 2 == 0 else { return nil }
        var lat = -90.0, lng = -180.0
        let chars = Array(digits)
        for pair in 0..<chars.count / 2 {
            guard let a = alphabet.firstIndex(of: chars[pair * 2]), let b = alphabet.firstIndex(of: chars[pair * 2 + 1]) else { return nil }
            lat += Double(a) * resolutions[pair]
            lng += Double(b) * resolutions[pair]
        }
        let half = resolutions[chars.count / 2 - 1] / 2
        return Coordinates(lat: round6(lat + half), lng: round6(lng + half))
    }

    /// A short code's full form nearest `reference`, decoded.
    static func recover(_ code: String, near reference: Coordinates) -> Coordinates? {
        let short = code.uppercased()
        guard let plus = short.firstIndex(of: "+") else { return nil }
        let padding = 8 - short.distance(from: short.startIndex, to: plus)
        guard padding > 0 else { return decode(short) }
        let resolution = pow(20.0, 2 - Double(padding) / 2)
        let half = resolution / 2
        let prefix = OpenLocationCode.encode(latitude: reference.lat, longitude: reference.lng).replacingOccurrences(of: "+", with: "").prefix(padding)
        guard let area = decode(String(prefix) + short) else { return nil }
        var lat = area.lat, lng = area.lng
        if reference.lat + half < lat, lat - resolution >= -90 { lat -= resolution }
        else if reference.lat - half > lat, lat + resolution <= 90 { lat += resolution }
        if reference.lng + half < lng { lng -= resolution } else if reference.lng - half > lng { lng += resolution }
        return Coordinates(lat: round6(lat), lng: round6(lng))
    }

    /// `Math.round`, which rounds halves up.
    private static func round6(_ value: Double) -> Double { (value * 1e6 + 0.5).rounded(.down) / 1e6 }
}
