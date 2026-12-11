import Foundation

/// A contact's postal address as one line to geocode: street lines, city, region with postcode, country.
nonisolated enum ContactAddress {
    static func line(street: String, city: String, region: String, postcode: String, country: String) -> String? {
        let streetLines = street.split(whereSeparator: \.isNewline).map(trimmed)
        let parts = streetLines + [trimmed(city), [region, postcode].map(trimmed).filter { !$0.isEmpty }.joined(separator: " "), trimmed(country)]
        let line = parts.filter { !$0.isEmpty }.joined(separator: ", ")
        return line.isEmpty ? nil : line
    }

    private static func trimmed(_ text: some StringProtocol) -> String {
        text.trimmingCharacters(in: .whitespacesAndNewlines.union(.init(charactersIn: ",")))
    }
}
