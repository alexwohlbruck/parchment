import Foundation

/// A line's bullet as the stop page draws it: Portolan's curated label, colour and outline where the pyramid knows the
/// line, else the feed's short name (or a short long name, or the mode's word) on its own colours.
public nonisolated struct LineBullet: Codable, Hashable, Sendable {
    public var label: String
    public var color: String?
    public var textColor: String?
    public var shape: String?

    public init(label: String, color: String? = nil, textColor: String? = nil, shape: String? = nil) {
        self.label = label
        self.color = color
        self.textColor = textColor
        self.shape = shape
    }

    /// `StationRouteBullet`'s choice between the curated bullet and the feed's own.
    public static func resolve(shortName: String?, longName: String?, color: String?, textColor: String?, type: RouteType.Value?,
                               curated: PortolanBullet?, translate: (String) -> String = { t($0, count: 1) }) -> LineBullet {
        LineBullet(
            label: curated?.label.nilIfEmpty ?? RouteType.bulletLabel(shortName: shortName, longName: longName, type: type, translate: translate),
            color: curated?.color ?? color,
            textColor: curated?.color == nil ? textColor : nil,
            shape: curated?.shape
        )
    }
}

/// What resolving bullets near a point needs: the pyramids and the route indexes of those covering the point.
public nonisolated struct BulletIndex: Sendable {
    public var regions: [PortolanIndexEntry]
    public var routes: [String: PortolanBullets.RouteIndex?]

    public init(regions: [PortolanIndexEntry] = [], routes: [String: PortolanBullets.RouteIndex?] = [:]) {
        self.regions = regions
        self.routes = routes
    }

    public func feeds(at point: Coordinates) -> [String] {
        PortolanBullets.feeds(at: point.lat, point.lng, regions: regions)
    }

    public func bullet(routeId: String, shortName: String?, longName: String?, color: String?, textColor: String?, type: RouteType.Value?,
                       at point: Coordinates?) -> LineBullet {
        let feeds = point.map(feeds(at:)) ?? Array(routes.keys)
        let curated = PortolanBullets.bullet(routeId: routeId, feeds: feeds, indexes: routes, routeType: type, name: shortName?.nilIfEmpty ?? longName)
        return LineBullet.resolve(shortName: shortName, longName: longName, color: color, textColor: textColor, type: type, curated: curated)
    }

    public func bullet(_ route: TransitDeparture.Route, at point: Coordinates?) -> LineBullet {
        bullet(routeId: route.id, shortName: route.shortName, longName: route.longName, color: route.color, textColor: route.textColor,
               type: RouteType.Value(gtfs: route.type), at: point)
    }
}
