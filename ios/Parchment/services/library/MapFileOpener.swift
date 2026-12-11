import Foundation
import ParchmentKit

/// A GPX, KML, KMZ or GeoJSON file opened from another app: imported through 17's reader into a new canvas named after
/// the file, then opened. The copy the system hands over is removed once read.
@MainActor
enum MapFileOpener {
    static let extensions: Set<String> = ["gpx", "kml", "kmz", "geojson"]

    static func accepts(_ url: URL) -> Bool {
        url.isFileURL && extensions.contains(url.pathExtension.lowercased())
    }

    static func open(_ url: URL) {
        let banners = BannerStore.shared
        guard AccountScope.shared.current != nil else {
            discard(url)
            return banners.error(t("platform.files.signIn"))
        }
        Task {
            defer { discard(url) }
            do {
                let result = try await GeoImportService.shared.read(file: url)
                let name = GeoRead.baseName(result.filename)
                let body = CanvasImport.add(result.collection, name: name, format: result.format.rawValue, to: .empty, in: nil).body
                let canvas = try await CanvasesStore.shared.create(CanvasMetadata(name: name), scheme: .serverKey, body: body.json)
                Router.shared.push(.canvasEditor(id: canvas.id))
            } catch let error as GeoRead.ImportError {
                banners.error(t("canvases.import.errors.\(error.key)"))
            } catch {
                banners.error(String(localized: "canvases.createFailed"))
            }
        }
    }

    /// Files copied into the app's Inbox are ours to delete; files opened in place belong to their app.
    private static func discard(_ url: URL) {
        guard url.pathComponents.contains("Inbox") else { return }
        try? FileManager.default.removeItem(at: url)
    }
}
