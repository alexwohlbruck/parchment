import AppIntents
import CoreSpotlight
import Foundation

/// A saved stop, for the departures widget and Siri.
public struct StopEntity: AppEntity {
    public static let typeDisplayRepresentation: TypeDisplayRepresentation = "platform.widget.chooseStop"
    public static let defaultQuery = StopQuery()

    public let id: String
    public let stop: PlatformSnapshot.Stop

    public init(_ stop: PlatformSnapshot.Stop) {
        id = stop.id
        self.stop = stop
    }

    public var displayRepresentation: DisplayRepresentation {
        DisplayRepresentation(title: "\(stop.name)", image: .init(systemName: "tram.fill"))
    }
}

public struct StopQuery: EntityQuery {
    public init() {}

    public func entities(for identifiers: [String]) async throws -> [StopEntity] {
        stops.filter { identifiers.contains($0.id) }
    }

    public func suggestedEntities() async throws -> [StopEntity] { stops }

    /// The first saved stop, so the widget shows a board before it's configured.
    public func defaultResult() async -> StopEntity? { stops.first }

    private var stops: [StopEntity] { (PlatformSnapshotFile.read()?.stops ?? []).map(StopEntity.init) }
}

/// Home, Work, School or a custom frequent, for the trip time widget.
public struct FrequentEntity: AppEntity {
    public static let typeDisplayRepresentation: TypeDisplayRepresentation = "platform.widget.choosePlace"
    public static let defaultQuery = FrequentQuery()

    public let id: String
    public let frequent: PlatformSnapshot.Frequent

    public init(_ frequent: PlatformSnapshot.Frequent) {
        id = frequent.id
        self.frequent = frequent
    }

    public var displayRepresentation: DisplayRepresentation {
        DisplayRepresentation(title: "\(frequent.name)", image: .init(systemName: FrequentEntity.symbol(frequent.type)))
    }

    public static func symbol(_ type: String) -> String {
        switch type {
        case "home": "house.fill"
        case "work": "briefcase.fill"
        case "school": "graduationcap.fill"
        default: "star.fill"
        }
    }
}

public struct FrequentQuery: EntityQuery {
    public init() {}

    public func entities(for identifiers: [String]) async throws -> [FrequentEntity] {
        frequents.filter { identifiers.contains($0.id) }
    }

    public func suggestedEntities() async throws -> [FrequentEntity] { frequents }

    /// Home first, so the widget works before it's configured.
    public func defaultResult() async -> FrequentEntity? { PlatformSnapshotFile.read()?.home.map(FrequentEntity.init) }

    private var frequents: [FrequentEntity] { (PlatformSnapshotFile.read()?.frequents ?? []).map(FrequentEntity.init) }
}

/// A saved place or frequent, for Siri, Shortcuts and Spotlight.
public struct PlaceEntity: IndexedEntity {
    public static let typeDisplayRepresentation: TypeDisplayRepresentation = "platform.widget.choosePlace"
    public static let defaultQuery = PlaceEntityQuery()

    public let id: String
    public let name: String
    public let subtitle: String?
    public let coordinates: Coordinates
    public let path: String
    /// The collections it's saved in, so Spotlight finds a place by its list's name too.
    public let collections: [String]

    public init(_ place: PlatformSnapshot.Place) {
        id = place.id
        name = place.name
        subtitle = place.address
        coordinates = place.coordinates
        path = place.path
        collections = place.collections
    }

    public init(_ frequent: PlatformSnapshot.Frequent) {
        id = frequent.id
        name = frequent.name
        subtitle = nil
        coordinates = frequent.coordinates
        path = frequent.path
        collections = []
    }

    public var displayRepresentation: DisplayRepresentation {
        DisplayRepresentation(title: "\(name)", subtitle: subtitle.map { "\($0)" })
    }

    public var attributeSet: CSSearchableItemAttributeSet {
        let attributes = CSSearchableItemAttributeSet()
        attributes.title = name
        attributes.contentDescription = ([subtitle] + collections).compactMap { $0 }.joined(separator: " · ")
        attributes.keywords = collections
        attributes.namedLocation = name
        attributes.supportsNavigation = true
        attributes.latitude = NSNumber(value: coordinates.lat)
        attributes.longitude = NSNumber(value: coordinates.lng)
        return attributes
    }
}

public struct PlaceEntityQuery: EntityStringQuery {
    public init() {}

    public func entities(for identifiers: [String]) async throws -> [PlaceEntity] {
        all.filter { identifiers.contains($0.id) }
    }

    public func entities(matching string: String) async throws -> [PlaceEntity] {
        all.filter { $0.name.localizedStandardContains(string) || ($0.subtitle?.localizedStandardContains(string) ?? false) }
    }

    public func suggestedEntities() async throws -> [PlaceEntity] { all }

    private var all: [PlaceEntity] {
        guard let snapshot = PlatformSnapshotFile.read() else { return [] }
        return snapshot.frequents.map(PlaceEntity.init) + snapshot.places.map(PlaceEntity.init)
    }
}

/// The planner's single modes.
public enum TravelModeEnum: String, AppEnum {
    case driving, walking, biking, transit

    public static let typeDisplayRepresentation: TypeDisplayRepresentation = "directions.colorBy.mode"
    public static let caseDisplayRepresentations: [TravelModeEnum: DisplayRepresentation] = [
        .driving: DisplayRepresentation(title: "directions.modes.driving", image: .init(systemName: "car.fill")),
        .walking: DisplayRepresentation(title: "directions.modes.walking", image: .init(systemName: "figure.walk")),
        .biking: DisplayRepresentation(title: "directions.modes.cycling", image: .init(systemName: "bicycle")),
        .transit: DisplayRepresentation(title: "directions.modes.transit", image: .init(systemName: "tram.fill")),
    ]

    /// The mode's name, as the planner's mode picker says it.
    public static func title(_ mode: String?) -> String {
        switch mode {
        case "walking": t("directions.modes.walking")
        case "biking", "cycling": t("directions.modes.cycling")
        case "transit", "bus", "tram", "subway", "rail", "ferry": t("directions.modes.transit")
        default: t("directions.modes.driving")
        }
    }

    /// The SF Symbol a planner mode reads as, `multi` and unknowns as a car.
    public static func symbol(_ mode: String?) -> String {
        switch mode {
        case "walking": "figure.walk"
        case "biking", "cycling": "bicycle"
        case "transit", "bus", "tram", "subway", "rail", "ferry": "tram.fill"
        default: "car.fill"
        }
    }
}
