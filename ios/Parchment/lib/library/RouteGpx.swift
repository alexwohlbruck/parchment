import Foundation

/// The web's lib/library/route-gpx.ts: a route's waypoints as a `<rte>`, for devices that navigate point to point,
/// and its full path as a `<trk>`, for those that follow lines.
nonisolated enum RouteGpx {
    static func gpx(name: String, description: String?, mode: String, body: RouteBody) -> String {
        let track = ExportGeo.routeTrack(name: name, description: description, mode: mode, body: body)
        let points = body.waypoints.map { GpxRoute.Point(position: [$0.lng, $0.lat], name: $0.name) }
        return GeoWrite.toGpx(body.geometry.count > 1 ? [track] : [], name: name, routes: [GpxRoute(name: name, points: points)])
    }
}
