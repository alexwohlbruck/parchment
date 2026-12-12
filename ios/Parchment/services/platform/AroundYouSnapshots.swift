import CoreLocation
import Foundation
import MapLibre
import ParchmentKit
import UIKit

/// Around you's maps (23i): widgets can't run the map engine, so the app draws the user's own basemap around them with
/// the engine's snapshotter, at each widget size, light and dark, and leaves the overlays to the widget.
@MainActor
enum AroundYouSnapshots {
    /// Draws whatever is missing, old or drawn somewhere else.
    static func draw(at center: Coordinates, into feed: inout WidgetFeed, now: Date = .now) async {
        for size in AroundYou.sizes {
            for dark in [false, true] {
                let key = MapSnapshot.key(size.family, dark: dark)
                guard AroundYou.needsRedraw(feed.maps[key], here: center, now: now), let style = SnapshotStyle.file(dark: dark, name: "around-you") else { continue }
                let frame = MapFrame(center: center, zoom: size.zoom, width: size.width, height: size.height)
                guard let image = await snapshot(style: style.url, frame: frame, scale: size.family == "large" ? 2 : 3),
                      let data = image.jpegData(compressionQuality: 0.85) else { continue }
                let file = "around-you-\(key).jpg"
                try? AppGroup.write(data, to: file)
                feed.maps[key] = MapSnapshot(file: file, frame: frame, drawnAt: now, attribution: style.attribution)
            }
        }
    }

    private static func snapshot(style: URL, frame: MapFrame, scale: CGFloat) async -> UIImage? {
        let camera = MLNMapCamera()
        camera.centerCoordinate = CLLocationCoordinate2D(latitude: frame.center.lat, longitude: frame.center.lng)
        let options = MLNMapSnapshotOptions(styleURL: style, camera: camera, size: CGSize(width: frame.width, height: frame.height))
        options.zoomLevel = frame.zoom
        options.scale = scale
        return await SnapshotStyle.take(options)
    }
}
