import Foundation

/// Link building as the web's `URL` and `URLSearchParams` do it, so a ported link matches the web's to the byte.
nonisolated enum WebLink {
    /// `base` with `query` appended in order, form-encoded (spaces as `+`, everything but `*-._` and alphanumerics escaped).
    static func build(_ base: String, _ query: [(String, String)]) -> String {
        guard !query.isEmpty else { return base }
        let joined = query.map { "\(formEncode($0.0))=\(formEncode($0.1))" }.joined(separator: "&")
        return base + (base.contains("?") ? "&" : "?") + joined
    }

    static func formEncode(_ text: String) -> String {
        var out = ""
        for byte in text.utf8 {
            switch byte {
            case UInt8(ascii: "a")...UInt8(ascii: "z"), UInt8(ascii: "A")...UInt8(ascii: "Z"), UInt8(ascii: "0")...UInt8(ascii: "9"),
                 UInt8(ascii: "*"), UInt8(ascii: "-"), UInt8(ascii: "."), UInt8(ascii: "_"):
                out.append(Character(UnicodeScalar(byte)))
            case UInt8(ascii: " "):
                out.append("+")
            default:
                out += String(format: "%%%02X", byte)
            }
        }
        return out
    }

    /// The lowercased host of an http(s) URL, or nil when it isn't one.
    static func host(_ raw: String) -> String? {
        guard let url = URL(string: raw.trimmingCharacters(in: .whitespaces)), let scheme = url.scheme?.lowercased(),
              scheme == "http" || scheme == "https", let host = url.host(), !host.isEmpty else { return nil }
        return host.lowercased()
    }

    /// "grownyc.org" for a page on www.grownyc.org; the url itself when it won't parse.
    static func siteName(_ url: String) -> String {
        guard let host = URL(string: url)?.host()?.lowercased() else { return url }
        return host.hasPrefix("www.") ? String(host.dropFirst(4)) : host
    }
}
