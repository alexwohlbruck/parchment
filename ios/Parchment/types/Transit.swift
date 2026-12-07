/// `RouteDetail` (`transit.types.ts`): a line as `/transit/route-detail` describes it. The line page (15c) adds its
/// stops and shape.
nonisolated struct TransitRouteDetail: Decodable, Equatable, Sendable {
    var feedId: String
    var routeId: String
    var routeShortName: String?
    var routeLongName: String?
    var routeColor: String?
    var routeTextColor: String?
    var routeType: Int?
    var agencyName: String?
}
