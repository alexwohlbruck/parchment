import ParchmentKit
import SwiftUI
import WatchKit

/// What a map opens on: overlays to frame, or the user to follow.
struct WatchMapTarget: Hashable {
    static let padding = 24.0
    static let closest = 16.0

    var overlays = MapOverlays()
    var selected: String?
    /// Centre on the user and follow, rather than framing the overlays.
    var follows = false
    /// More points to frame beside the overlays.
    var frame: [Coordinates] = []

    static let here = WatchMapTarget(follows: true)

    static func place(_ destination: WatchDestination, route: [Coordinates] = []) -> WatchMapTarget {
        let pin = MapPin.place(destination.name, at: destination.coordinates)
        return WatchMapTarget(overlays: MapOverlays(pins: [pin], route: route), selected: route.isEmpty ? pin.id : nil)
    }

    /// A saved offline area, framed.
    static func area(_ bounds: GeoBounds) -> WatchMapTarget {
        WatchMapTarget(frame: bounds.corners)
    }

    static func friend(_ friend: WatchContext.Friend) -> WatchMapTarget {
        let pin = MapPin.friend(friend)
        return WatchMapTarget(overlays: MapOverlays(pins: [pin]), selected: pin.id)
    }

    /// A camera model for a map of `viewport`'s size.
    func model(in viewport: CGSize) -> MapCameraModel {
        let points = overlays.pins.map(\.coordinates) + overlays.route + frame
        if !follows, let framed = MapCamera.fitting(points, in: viewport, padding: Self.padding, maxZoom: Self.closest) {
            return MapCameraModel(camera: framed, following: false)
        }
        let here = MapLocationService.shared.fix?.coordinates ?? WatchContextStore.shared.context?.phoneLocation
        return MapCameraModel(camera: MapCamera(center: here ?? Coordinates(lat: 0, lng: 0), zoom: here == nil ? 2 : Self.closest), following: true)
    }

    static var screen: CGSize { WKInterfaceDevice.current().screenBounds.size }
}
