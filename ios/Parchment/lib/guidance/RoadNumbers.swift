import Foundation

// The web's `lib/guidance/road-numbers.ts`: road numbers as US navigation reads them aloud, "I-485" as "I 4 85".

nonisolated enum RoadNumbers {
    private static let states: Set<String> = [
        "AL", "AK", "AZ", "AR", "CA", "CO", "CT", "DE", "FL", "GA", "HI", "ID", "IL", "IN", "IA", "KS", "KY", "LA", "ME", "MD",
        "MA", "MI", "MN", "MS", "MO", "MT", "NE", "NV", "NH", "NJ", "NM", "NY", "NC", "ND", "OH", "OK", "OR", "PA", "RI", "SC",
        "SD", "TN", "TX", "UT", "VT", "VA", "WA", "WV", "WI", "WY", "SR",
    ]
    nonisolated(unsafe) private static let road = /\b(I|US|[A-Z]{2})[- ](\d{1,4})([NSEW]?)\b/

    /// "485" as "4 85", "405" as "4 oh 5", "1010" as "10 10"; one and two digits stay whole.
    static func spokenNumber(_ digits: String, zero: String) -> String {
        let d = Array(digits)
        switch d.count {
        case 3: return "\(d[0]) " + (d[1] == "0" ? "\(zero) \(d[2])" : String(d[1...]))
        case 4: return String(d[0...1]) + " " + (d[2] == "0" ? "\(zero) \(d[3])" : String(d[2...]))
        default: return digits
        }
    }

    /// Rewrites the road numbers in `text` the way they're said, for a speech `language` such as `en-US` or `es-ES`.
    static func spoken(_ text: String, language: String) -> String {
        let zero = language.lowercased().hasPrefix("es") ? "cero" : "oh"
        return text.replacing(road) { match in
            let (whole, prefix, digits, bound) = match.output
            guard prefix == "I" || prefix == "US" || states.contains(String(prefix)) else { return String(whole) }
            let name = prefix == "I" ? "I" : prefix.map(String.init).joined(separator: " ")
            return [name, spokenNumber(String(digits), zero: zero), String(bound)].filter { !$0.isEmpty }.joined(separator: " ")
        }
    }
}
