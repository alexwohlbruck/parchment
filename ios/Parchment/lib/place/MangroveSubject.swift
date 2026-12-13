import Foundation
import ParchmentKit

/// `server/src/lib/place/mangrove.ts` and the `mangrove-reviews` package's `escapeGeoSub`: how Mangrove names a place.
nonisolated enum MangroveSubject {
    /// Metres around the place's centre that a review's location may fall within.
    private static let uncertainty = 50
    private static let maresiPrefix = "urn:maresi:"

    /// The `geo:` URI Mangrove files place reviews under, matched by proximity and a loose name comparison.
    static func subject(name: String, lat: Double, lng: Double) -> String {
        "geo:\(JSONText.number(lat)),\(JSONText.number(lng))?q=\(encodeURIComponent(name))&u=\(uncertainty)"
    }

    /// The signature an edit or delete targets: an edit's subject points at the original review.
    static func originalSignature(signature: String, sub: String, action: String?) -> String {
        action == "edit" && sub.hasPrefix(maresiPrefix) ? String(sub.dropFirst(maresiPrefix.count)) : signature
    }

    /// A `geo:` subject with its `q` re-escaped as the Mangrove Review Standard asks, for querying reviews.
    static func escapeGeo(_ sub: String) -> String {
        guard sub.hasPrefix("geo:"), let queryStart = sub.firstIndex(of: "?") else { return sub }
        let base = sub[..<queryStart]
        var q: [String] = []
        var rest: [(String, String)] = []
        var hasQ = false
        for pair in sub[sub.index(after: queryStart)...].split(separator: "&", omittingEmptySubsequences: true) {
            let parts = pair.split(separator: "=", maxSplits: 1, omittingEmptySubsequences: false).map(String.init)
            let key = formDecode(parts[0]), value = parts.count > 1 ? formDecode(parts[1]) : ""
            if key == "q" {
                hasQ = true
                q.append(value.trimmingCharacters(in: .whitespaces))
            } else if !key.trimmingCharacters(in: .whitespaces).isEmpty && value.isEmpty {
                q += ["&", key.trimmingCharacters(in: .whitespaces)]
            } else {
                rest.append((key, value))
            }
        }
        guard hasQ || !q.isEmpty else { return sub }
        return "\(base)?q=\(encodeURIComponent(q.joined(separator: " ")))" + rest.map { "&\($0.0)=\($0.1)" }.joined()
    }

    /// JavaScript's `encodeURIComponent`.
    static func encodeURIComponent(_ text: String) -> String {
        var allowed = CharacterSet.alphanumerics.intersection(CharacterSet(charactersIn: Unicode.Scalar(0)..<Unicode.Scalar(128)))
        allowed.insert(charactersIn: "-_.!~*'()")
        return text.addingPercentEncoding(withAllowedCharacters: allowed) ?? text
    }

    private static func formDecode(_ text: String) -> String {
        text.replacingOccurrences(of: "+", with: " ").removingPercentEncoding ?? text
    }
}
