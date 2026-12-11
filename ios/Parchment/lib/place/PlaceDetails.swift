import ParchmentKit

/// Port of `web/src/lib/place/place-details.ts`.
nonisolated enum PlaceDetails {
    /// Every website, else the single one.
    static func websites(_ place: Place?) -> [String] {
        if let all = place?.contactInfo?.websites?.value, !all.isEmpty { return all }
        return place?.contactInfo?.website.map { [$0.value] } ?? []
    }

    static func cuisines(_ cuisine: String?) -> [String]? {
        guard let cuisine, !cuisine.isEmpty else { return nil }
        return cuisine.split(separator: ";", omittingEmptySubsequences: false).map { part in
            let name = part.trimmingCharacters(in: .whitespaces).replacingOccurrences(of: "_", with: " ")
            return name.prefix(1).uppercased() + name.dropFirst()
        }
    }

    struct Wifi: Equatable {
        enum Access: String { case available, free, customers, paid }

        var access: Access
        var ssid: String?
        var password: String?

        var labelKey: String { "place.details.wifi.\(access.rawValue)" }
    }

    static func wifi(_ tags: [String: String]) -> Wifi? {
        guard let access = tags["internet_access"], access != "no" else { return nil }
        let fee = tags["internet_access:fee"]
        let kind: Wifi.Access =
            access == "free" || fee == "no" ? .free
            : access == "customers" ? .customers
            : fee == "yes" ? .paid
            : .available
        return Wifi(access: kind, ssid: tags["internet_access:ssid"], password: tags["internet_access:password"])
    }

    /// One line: the street, then the neighbourhood and city, then the postcode or region when there's no street.
    static func formatAddress(_ address: Address?) -> String {
        guard let address else { return "" }
        var parts: [String] = []
        let street = [address.street1, address.street2].compactMap { $0?.nilIfEmpty }
        if !street.isEmpty { parts.append(street.joined(separator: " ")) }
        let neighborhood = address.neighborhood?.nilIfEmpty
        let locality = address.locality?.nilIfEmpty
        if let neighborhood, let locality {
            parts.append("\(neighborhood), \(locality)")
        } else if let place = neighborhood ?? locality {
            parts.append(place)
        }
        if let postalCode = address.postalCode?.nilIfEmpty, street.isEmpty {
            parts.append(postalCode)
        } else if let region = address.region?.nilIfEmpty, street.isEmpty, address.postalCode?.nilIfEmpty == nil {
            parts.append(region)
        }
        return parts.joined(separator: ", ")
    }

    /// The first photo marked as the brand's logo.
    static func logo(_ place: Place?) -> PlacePhoto? {
        place?.photos.first { $0.value.isLogo == true }?.value
    }

    /// The photos for the gallery: every one but the logo.
    static func galleryPhotos(_ place: Place?) -> [PlacePhoto] {
        (place?.photos ?? []).map(\.value).filter { $0.isLogo != true }
    }
}
