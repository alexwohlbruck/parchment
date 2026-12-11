import Foundation
import ParchmentKit

/// The web's lib/data-export/export-archive.ts: an export laid out as files, and packed into one download.
nonisolated enum ExportArchive {
    typealias Module = ExportFormat.Module
    typealias Issue = ExportDocuments.Issue

    enum FileFormat: String, Sendable {
        case json, geojson, kml, gpx

        var mimeType: String {
            switch self {
            case .json: "application/json"
            case .geojson: "application/geo+json"
            case .kml: "application/vnd.google-earth.kml+xml"
            case .gpx: "application/gpx+xml"
            }
        }
    }

    struct File: Equatable, Sendable {
        var path: String
        var module: Module
        var format: FileFormat
        var content: String
    }

    struct Package: Equatable, Sendable {
        var data: Data
        var filename: String
        var mimeType: String
    }

    static let manifestPath = "manifest.json"
    static let zipMimeType = "application/zip"

    /// The exported modules, in their fixed order.
    static func modules(_ data: [Module: JSONValue]) -> [Module] {
        Module.allCases.filter { data[$0] != nil }
    }

    private static func openFormatFiles(_ module: Module, _ data: JSONValue) -> [File] {
        switch module {
        case .library:
            let places = ExportGeo.libraryPlaces(data)
            guard !places.isEmpty else { return [] }
            return [
                File(path: "library-places.geojson", module: module, format: .geojson, content: JSONText.string(GeoFeature.collection(places))),
                File(path: "library-places.kml", module: module, format: .kml, content: GeoWrite.toKml(places, name: "Saved places")),
            ]
        case .routes:
            let tracks = ExportGeo.routeTracks(data["routes"]?.arrayValue ?? [])
            guard !tracks.isEmpty else { return [] }
            return [File(path: "routes.gpx", module: module, format: .gpx, content: GeoWrite.toGpx(tracks, name: "Saved routes"))]
        default:
            return []
        }
    }

    /// One native JSON file per module, plus the open formats that fit it.
    static func files(_ data: [Module: JSONValue], meta: ExportFormat.Meta) -> [File] {
        modules(data).flatMap { module in
            [File(path: "\(module.slug).json", module: module, format: .json,
                  content: ExportFormat.serialize(ExportFormat.document(module, data: data[module]!, meta: meta)))]
                + openFormatFiles(module, data[module]!)
        }
    }

    static func manifest(_ data: [Module: JSONValue], files: [File], meta: ExportFormat.Meta, issues: [Issue] = [],
                         failedModules: [Module] = []) -> JSONValue {
        [
            "format": .string(ExportFormat.format), "version": .number(Double(ExportFormat.version)),
            "exportedAt": .string(meta.exportedAt), "appVersion": .string(meta.appVersion),
            "modules": .array(modules(data).map { .string($0.rawValue) }),
            "files": .array(files.map { ["path": .string($0.path), "module": .string($0.module.rawValue), "format": .string($0.format.rawValue)] }),
            "issues": .array(issues.map(\.json)),
            "failedModules": .array(failedModules.map { .string($0.rawValue) }),
        ]
    }

    /// `YYYY-MM-DD` of an ISO timestamp, in the device's time zone as dayjs formats it.
    static func day(_ iso: String, timeZone: TimeZone = .current) -> String {
        guard let date = ISODate.parse(iso) else { return String(iso.prefix(10)) }
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = timeZone
        let parts = calendar.dateComponents([.year, .month, .day], from: date)
        return String(format: "%04d-%02d-%02d", parts.year ?? 0, parts.month ?? 0, parts.day ?? 0)
    }

    /// A single file when that is all there is, otherwise a zip with a manifest listing every file, anything this device
    /// couldn't decrypt, and any module that couldn't be fetched.
    static func package(_ data: [Module: JSONValue], meta: ExportFormat.Meta, issues: [Issue] = [], failedModules: [Module] = [],
                        timeZone: TimeZone = .current) -> Package {
        let files = files(data, meta: meta)
        let modules = modules(data)
        let date = day(meta.exportedAt, timeZone: timeZone)
        let name = modules.count == 1 ? "parchment-\(modules[0].slug)-\(date)" : "parchment-export-\(date)"

        if files.count == 1, issues.isEmpty, failedModules.isEmpty, let file = files.first {
            return Package(data: Data(file.content.utf8), filename: "\(name).\(file.format.rawValue)", mimeType: file.format.mimeType)
        }

        let manifest = PrettyJSON.string(manifest(data, files: files, meta: meta, issues: issues, failedModules: failedModules)) + "\n"
        let entries = [ZipWrite.Entry(path: manifestPath, data: Data(manifest.utf8))]
            + files.map { ZipWrite.Entry(path: $0.path, data: Data($0.content.utf8)) }
        return Package(data: ZipWrite.archive(entries), filename: "\(name).zip", mimeType: zipMimeType)
    }
}
