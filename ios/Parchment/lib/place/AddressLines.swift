import ParchmentKit

/// Port of `web/src/lib/place/address-lines.ts`.
nonisolated enum AddressLines {
    /// The first line: the street, or a formatted address given on its own.
    static func display(_ address: Address?) -> String {
        guard let address else { return "" }
        if let formatted = address.formatted, address.street1 == nil { return formatted }
        return address.street1 ?? ""
    }

    /// The city line under the street.
    static func secondary(_ address: Address?) -> String {
        guard let address, !(address.formatted != nil && address.street1 == nil), let locality = address.locality, !locality.isEmpty
        else { return "" }
        let region = address.region.map { ", \($0)" } ?? ""
        return "\(locality)\(region) \(address.postalCode ?? "")".trimmingCharacters(in: .whitespaces)
    }

    /// The address as a row shows it: the street over the city, or the city alone when there's no street.
    static func rows(_ address: Address?) -> (value: String, detail: String) {
        let street = display(address), city = secondary(address)
        return street.isEmpty ? (city, "") : (street, city)
    }

    static func full(_ address: Address?) -> String {
        guard let address else { return "" }
        if let formatted = address.formatted, !formatted.isEmpty { return formatted }
        return [address.street1, address.locality, address.region, address.postalCode]
            .compactMap { $0 }.filter { !$0.isEmpty }.joined(separator: ", ")
    }
}
