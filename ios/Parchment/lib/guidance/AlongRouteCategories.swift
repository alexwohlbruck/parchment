import Foundation

// The web's `lib/guidance/along-route-categories.ts`: what people look for mid-trip, per way of travelling, as search
// presets. Labels come from `guidance.ahead.categories.<key>`.

nonisolated enum AheadCategoryKey: String, CaseIterable, Equatable, Sendable {
    case fuel, charging, coffee, food, restrooms, parking, water, bikeRepair

    var presetIds: [String] {
        switch self {
        case .fuel: ["amenity/fuel"]
        case .charging: ["amenity/charging_station"]
        case .coffee: ["amenity/cafe"]
        case .food: ["amenity/fast_food", "amenity/restaurant"]
        case .restrooms: ["amenity/toilets"]
        case .parking: ["amenity/parking"]
        case .water: ["amenity/drinking_water"]
        case .bikeRepair: ["shop/bicycle", "amenity/bicycle_repair_station"]
        }
    }
}

nonisolated enum AlongRouteCategories {
    private static let byMode: [String: [AheadCategoryKey]] = [
        "driving": [.fuel, .charging, .coffee, .food, .restrooms, .parking],
        "cycling": [.coffee, .water, .bikeRepair, .food, .restrooms],
        "walking": [.coffee, .food, .restrooms, .water],
    ]

    static func aheadCategories(for mode: String) -> [AheadCategoryKey] {
        byMode[TravelMode.canonical(mode)] ?? byMode["driving"]!
    }
}
