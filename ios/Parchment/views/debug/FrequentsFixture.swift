#if DEBUG
import Foundation
import ParchmentKit

/// Up to six frequents, with a long custom name and one without an address. Debug screenshots only.
enum FrequentsFixture {
    private static let all: [(String, String, String, String?, Double, Double)] = [
        ("f1", "home", "Home", "1600 Pennsylvania Ave NW, Washington", 38.8977, -77.0365),
        ("f2", "work", "Office", "350 5th Ave, New York", 40.7484, -73.9857),
        ("f3", "custom", "Gym", "100 Main St", 39.9526, -75.1652),
        ("f4", "school", "MIT", "77 Massachusetts Ave, Cambridge", 42.3601, -71.0942),
        ("f5", "custom", "Grandma and Grandpa's lake house", "4821 North Lakeshore Scenic Drive, Traverse City", 44.7631, -85.6206),
        ("f6", "custom", "Climbing", nil, 39.96, -75.17),
    ]

    static func bookmarks(_ count: Int) -> [Bookmark] {
        all.prefix(count).compactMap { id, type, name, address, lat, lng in
            Bookmark(json: .object([
                "id": .string(id), "frequentType": .string(type), "name": .string(name),
                "address": address.map(JSONValue.string) ?? .null, "lat": .number(lat), "lng": .number(lng),
                "externalIds": .object(["osm": .string("node/\(id)")]),
            ]))
        }
    }
}
#endif
