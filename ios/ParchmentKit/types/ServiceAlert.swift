import Foundation

/// `ServiceAlert` (`transit.types.ts`): an agency's GTFS-RT alert.
public nonisolated struct ServiceAlert: Codable, Sendable, Equatable, Identifiable {
    public nonisolated struct ActivePeriod: Codable, Sendable, Equatable {
        public var start: String?
        public var end: String?

        public init(start: String? = nil, end: String? = nil) {
            self.start = start
            self.end = end
        }
    }

    public nonisolated struct InformedEntity: Codable, Sendable, Equatable {
        public var routeId: String?
        public var tripId: String?
        public var stopId: String?

        public init(routeId: String? = nil, tripId: String? = nil, stopId: String? = nil) {
            self.routeId = routeId
            self.tripId = tripId
            self.stopId = stopId
        }
    }

    public var id: String
    public var feedId: String?
    public var cause: String?
    public var effect: String
    public var severity: String
    public var header: String
    public var description: String?
    public var url: String?
    public var category: String?
    public var planned: Bool?
    public var postedAt: String?
    public var updatedAt: String?
    public var activePeriods: [ActivePeriod]
    public var informedEntities: [InformedEntity]

    public init(id: String, effect: String = "UNKNOWN_EFFECT", severity: String = "UNKNOWN_SEVERITY", header: String = "",
         description: String? = nil, url: String? = nil, postedAt: String? = nil, activePeriods: [ActivePeriod] = [],
         informedEntities: [InformedEntity] = []) {
        self.id = id
        self.effect = effect
        self.severity = severity
        self.header = header
        self.description = description
        self.url = url
        self.postedAt = postedAt
        self.activePeriods = activePeriods
        self.informedEntities = informedEntities
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decode(String.self, forKey: .id)
        feedId = c.lenient(String.self, .feedId)
        cause = c.lenient(String.self, .cause)
        effect = c.lenient(String.self, .effect) ?? "UNKNOWN_EFFECT"
        severity = c.lenient(String.self, .severity) ?? "UNKNOWN_SEVERITY"
        header = c.lenient(String.self, .header) ?? ""
        description = c.lenient(String.self, .description)
        url = c.lenient(String.self, .url)
        category = c.lenient(String.self, .category)
        planned = c.lenient(Bool.self, .planned)
        postedAt = c.lenient(String.self, .postedAt)
        updatedAt = c.lenient(String.self, .updatedAt)
        activePeriods = c.lenientArray(ActivePeriod.self, .activePeriods)
        informedEntities = c.lenientArray(InformedEntity.self, .informedEntities)
    }
}
