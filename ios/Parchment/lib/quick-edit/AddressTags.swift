import Foundation
import ParchmentKit

/// `address-tags.ts`: a geocoder's address as `addr:*` tags, and the lines the address field shows.
nonisolated enum AddressTags {
    /// The `addr:*` tags a geocoder result implies, ready to merge into a feature.
    static func tags(_ address: Address?) -> [String: String] {
        guard let address else { return [:] }
        var tags: [String: String] = [:]
        let (housenumber, street) = splitStreetLine(address.street1)
        tags["addr:housenumber"] = housenumber
        tags["addr:street"] = street
        tags["addr:unit"] = address.street2?.nilIfEmpty
        tags["addr:city"] = address.locality?.nilIfEmpty
        tags["addr:state"] = address.region?.nilIfEmpty
        tags["addr:postcode"] = address.postalCode?.nilIfEmpty
        tags["addr:country"] = address.countryCode?.nilIfEmpty?.uppercased()
        return tags
    }

    /// A suggestion's one line; some providers leave `formatted` empty.
    static func line(_ address: Address?) -> String {
        guard let address else { return "" }
        if let formatted = address.formatted?.nilIfEmpty { return formatted }
        let regionLine = [address.region, address.postalCode].compactMap { $0?.nilIfEmpty }.joined(separator: " ")
        return [address.street1?.nilIfEmpty, address.locality?.nilIfEmpty, regionLine.nilIfEmpty].compactMap { $0 }.joined(separator: ", ")
    }

    /// "155 New Bern St" as its house number and street; a line without a leading number is all street.
    static func splitStreetLine(_ line: String?) -> (housenumber: String?, street: String?) {
        guard let trimmed = line?.trimmingCharacters(in: .whitespacesAndNewlines).nilIfEmpty else { return (nil, nil) }
        if let match = trimmed.wholeMatch(of: #/(\d+[a-zA-Z]?(?:[-/]\d+[a-zA-Z]?)?)\s+(.+)/#) {
            return (String(match.1), String(match.2))
        }
        return (nil, trimmed)
    }

    /// The feature's address on one line, as the search field's placeholder.
    static func summary(_ tags: [String: String]) -> String {
        let line = [tags["addr:housenumber"], tags["addr:street"]].compactMap { $0?.nilIfEmpty }.joined(separator: " ")
        let rest = [tags["addr:city"], tags["addr:postcode"]].compactMap { $0?.nilIfEmpty }.joined(separator: " ")
        return [line, rest].filter { !$0.isEmpty }.joined(separator: ", ")
    }

    /// The geocoder returns bare fragments ("155") alongside real addresses; only these are worth a row.
    static func isSuggestion(_ address: Address?) -> Bool {
        address?.street1?.nilIfEmpty != nil || address?.formatted?.nilIfEmpty != nil
    }
}
