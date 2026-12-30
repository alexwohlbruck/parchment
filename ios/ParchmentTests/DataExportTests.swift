import Foundation
import ParchmentKit
@testable import Parchment
@testable import ParchmentKit
import Testing

/// The web's export-format, export-archive, export-geo and export-documents tests, over the same fixture
/// (`web/src/test/fixtures/data-export/export-fixtures.ts`, written out as `Fixtures/data-export/export.json`).
nonisolated enum ExportFixture {
    static let folder = URL(fileURLWithPath: #filePath).deletingLastPathComponent().appending(path: "Fixtures/data-export")

    static let root: JSONValue = {
        let data = try! Data(contentsOf: folder.appending(path: "export.json"))
        return try! JSONDecoder().decode(JSONValue.self, from: data)
    }()

    static let meta = ExportFormat.Meta(exportedAt: root["meta"]!["exportedAt"]!.stringValue!,
                                        appVersion: root["meta"]!["appVersion"]!.stringValue!)

    static var data: [ExportFormat.Module: JSONValue] {
        Dictionary(uniqueKeysWithValues: ExportFormat.Module.allCases.map { ($0, root["data"]![$0.rawValue]!) })
    }

    static func unzip(_ data: Data) -> [String: String] {
        Dictionary(uniqueKeysWithValues: ZipRead.entries(data) { _ in true }.map { ($0.path, String(decoding: $0.data, as: UTF8.self)) })
    }

    static func json(_ text: String?) -> JSONValue? {
        text.flatMap { try? JSONDecoder().decode(JSONValue.self, from: Data($0.utf8)) }
    }
}

struct ExportFormatTests {
    @Test(arguments: ExportFormat.Module.allCases)
    func readsEachModuleBackExactlyAsWritten(module: ExportFormat.Module) throws {
        let document = ExportFormat.document(module, data: ExportFixture.data[module]!, meta: ExportFixture.meta)
        let read = try ExportFormat.read(ExportFormat.serialize(document))
        #expect(read.module == module)
        #expect(read.document == document)
    }

    @Test func namesItsFormatVersionAndModule() {
        let text = ExportFormat.serialize(ExportFormat.document(.routes, data: ExportFixture.data[.routes]!, meta: ExportFixture.meta))
        let document = ExportFixture.json(text)!
        #expect(document["format"] == "parchment-export")
        #expect(document["version"] == .number(1))
        #expect(document["module"] == "routes")
        #expect(document["exportedAt"]?.stringValue == ExportFixture.meta.exportedAt)
        #expect(document["appVersion"]?.stringValue == ExportFixture.meta.appVersion)
        #expect(text.hasPrefix("{\n  \"format\": \"parchment-export\",\n  \"version\": 1,\n  \"module\": \"routes\""))
        #expect(text.hasSuffix("}\n"))
    }

    @Test(arguments: [
        ("not json", ExportFormat.ReadError.notJSON),
        (#"{"type":"FeatureCollection","features":[]}"#, .notExport),
        (#"{"format":"parchment-export","version":2,"module":"routes","data":{}}"#, .unsupportedVersion),
        (#"{"format":"parchment-export","version":1,"module":"photos","data":{}}"#, .unknownModule),
        (#"{"format":"parchment-export","version":1,"module":"routes"}"#, .missingData),
    ])
    func refuses(text: String, error: ExportFormat.ReadError) {
        #expect(throws: error) { try ExportFormat.read(text) }
    }

    @Test func slugsModuleNamesForFiles() {
        #expect(ExportFormat.Module.osmEdits.slug == "osm-edits")
        #expect(ExportFormat.Module.library.slug == "library")
    }
}

struct ExportArchiveTests {
    @Test func writesOneJSONFilePerModulePlusOpenFormats() {
        #expect(ExportArchive.files(ExportFixture.data, meta: ExportFixture.meta).map(\.path) == [
            "library.json", "library-places.geojson", "library-places.kml", "routes.json", "routes.gpx", "vehicles.json",
            "preferences.json", "history.json", "friends.json", "integrations.json", "osm-edits.json", "account.json",
        ])
    }

    @Test func writesNoOpenFormatForALibraryWithNoPlaces() {
        var library = ExportFixture.data[.library]!.objectValue!
        library["bookmarks"] = []
        library["collections"] = []
        #expect(ExportArchive.files([.library: .object(library)], meta: ExportFixture.meta).map(\.path) == ["library.json"])
    }

    @Test func zipsEveryModuleWithAManifest() {
        let package = ExportArchive.package(ExportFixture.data, meta: ExportFixture.meta, timeZone: .gmt)
        let files = ExportFixture.unzip(package.data)
        let manifest = ExportFixture.json(files[ExportArchive.manifestPath])!
        #expect(package.filename == "parchment-export-2026-11-27.zip")
        #expect(package.mimeType == "application/zip")
        #expect(manifest["modules"]?.arrayValue?.count == 9)
        #expect(manifest["files"]?.arrayValue?.compactMap { $0["path"]?.stringValue }.sorted()
            == files.keys.filter { $0 != ExportArchive.manifestPath }.sorted())
    }

    @Test func roundTripsEachModuleThroughTheArchive() throws {
        let files = ExportFixture.unzip(ExportArchive.package(ExportFixture.data, meta: ExportFixture.meta).data)
        #expect(try ExportFormat.read(files["library.json"]!).document["data"] == ExportFixture.data[.library])
        #expect(try ExportFormat.read(files["osm-edits.json"]!).document["data"] == ExportFixture.data[.osmEdits])
    }

    @Test func handsOverASingleModuleAsItsOwnFile() {
        let package = ExportArchive.package([.vehicles: ExportFixture.data[.vehicles]!], meta: ExportFixture.meta, timeZone: .gmt)
        #expect(package.filename == "parchment-vehicles-2026-11-27.json")
        #expect(package.mimeType == "application/json")
    }

    @Test func zipsASingleModuleThatComesWithOpenFormats() {
        let package = ExportArchive.package([.routes: ExportFixture.data[.routes]!], meta: ExportFixture.meta, timeZone: .gmt)
        #expect(package.filename == "parchment-routes-2026-11-27.zip")
        #expect(ExportFixture.unzip(package.data).keys.sorted() == [ExportArchive.manifestPath, "routes.gpx", "routes.json"])
    }

    @Test func listsWhatThisDeviceCouldNotDecrypt() {
        let issue = ExportDocuments.Issue(kind: .route, id: "r9", reason: .locked)
        let package = ExportArchive.package([.vehicles: ExportFixture.data[.vehicles]!], meta: ExportFixture.meta, issues: [issue])
        let manifest = ExportFixture.json(ExportFixture.unzip(package.data)[ExportArchive.manifestPath])!
        #expect(manifest["issues"] == [["kind": "route", "id": "r9", "reason": "locked"]])
    }

    @Test func listsTheModulesThatCouldNotBeFetched() {
        let package = ExportArchive.package([.vehicles: ExportFixture.data[.vehicles]!], meta: ExportFixture.meta, failedModules: [.routes],
                                            timeZone: .gmt)
        #expect(package.filename == "parchment-vehicles-2026-11-27.zip")
        #expect(ExportFixture.json(ExportFixture.unzip(package.data)[ExportArchive.manifestPath])?["failedModules"] == ["routes"])
    }

    /// An export the web made reads here document for document, so either client's archive is interchangeable.
    @Test func readsTheWebsArchive() throws {
        let zip = try Data(contentsOf: ExportFixture.folder.appending(path: "parchment-export-2026-11-27-web.zip"))
        let files = ExportFixture.unzip(zip)
        let native = ExportArchive.files(ExportFixture.data, meta: ExportFixture.meta)
        #expect(files.keys.sorted() == ([ExportArchive.manifestPath] + native.map(\.path)).sorted())
        for module in ExportFormat.Module.allCases {
            #expect(try ExportFormat.read(files["\(module.slug).json"]!).document["data"] == ExportFixture.data[module])
        }
        let manifest = ExportFixture.json(files[ExportArchive.manifestPath])!
        let ours = ExportArchive.manifest(ExportFixture.data, files: native, meta: ExportFixture.meta,
                                          issues: [.init(kind: .route, id: "r9", reason: .locked)])
        #expect(manifest == ours)
        #expect(ExportFixture.json(files["library-places.geojson"]) == ExportFixture.json(native[1].content))
    }

    @Test func writesAZipOtherReadersOpen() {
        let zip = ZipWrite.archive([.init(path: "a.txt", data: Data("hello hello hello hello".utf8)), .init(path: "b/c.json", data: Data("{}".utf8))])
        #expect(ExportFixture.unzip(zip) == ["a.txt": "hello hello hello hello", "b/c.json": "{}"])
        #expect(ZipWrite.crc32(Data("The quick brown fox jumps over the lazy dog".utf8)) == 0x414F_A339)
    }
}

struct ExportGeoTests {
    let places = ExportGeo.libraryPlaces(ExportFixture.data[.library]!)
    let tracks = ExportGeo.routeTracks(ExportFixture.data[.routes]!["routes"]!.arrayValue!)

    @Test func includesBookmarksAndPrivateCollectionsNamedAfterTheirCollections() {
        #expect(places.map(\.properties) == [
            ["name": "Café & Bar", "address": "2 Elm St", "collections": "Coffee", "osm": "node/1"],
            ["name": "Clinic <East>", "address": "1 Main St", "collections": "Doctors", "osm": "node/7"],
        ])
        #expect(places[0].geometry == .point([-73.98, 40.75]))
    }

    @Test func readsBackFromGeoJSONAndKMLWithTheSamePlaces() throws {
        let geojson = try GeoRead.parse(JSONText.string(GeoFeature.collection(places)), filename: "places.geojson").collection
        let kml = try GeoRead.parse(GeoWrite.toKml(places, name: "Saved places"), filename: "places.kml").collection
        for parsed in [geojson, kml] {
            let features = (parsed["features"]?.arrayValue ?? []).map(GeoFeature.init(json:))
            #expect(features.map(\.properties) == places.map(\.properties))
            #expect(features.map(\.geometry) == places.map(\.geometry))
        }
    }

    @Test func carriesElevationWhenItLinesUpWithThePath() {
        #expect(tracks[0].geometry == .lineString([[-80, 35, 200], [-80.05, 35.05, 210], [-80.1, 35.1, 205]]))
    }

    @Test func leavesElevationOutWhenItDoesNotMatch() {
        var route = ExportFixture.data[.routes]!["routes"]!.arrayValue![0].objectValue!
        var body = route["body"]!.objectValue!
        body["elevation"] = [1]
        route["body"] = .object(body)
        guard case .lineString(let positions) = ExportGeo.routeTracks([.object(route)])[0].geometry else { Issue.record(); return }
        #expect(positions[0] == [-80, 35])
    }

    @Test func skipsARouteWithNoPathToDraw() {
        var route = ExportFixture.data[.routes]!["routes"]!.arrayValue![0].objectValue!
        var body = route["body"]!.objectValue!
        body["geometry"] = [[-80, 35]]
        route["body"] = .object(body)
        #expect(ExportGeo.routeTracks([.object(route)]).isEmpty)
    }

    @Test func writesAGPXTrackWithItsNameAndElevation() throws {
        let gpx = GeoWrite.toGpx(tracks, name: "Saved routes")
        #expect(gpx.contains("<trk><name>Greenway loop</name>"))
        #expect(gpx.contains("<ele>210</ele>"))
        let track = GeoFeature(json: try GeoRead.parse(gpx, filename: "routes.gpx").collection["features"]!.arrayValue![0])
        #expect(track.properties["name"] == "Greenway loop")
        #expect(track.geometry == tracks[0].geometry)
    }
}

struct ExportDocumentsTests {
    let stamp: [String: JSONValue] = ["createdAt": "2026-01-01T00:00:00Z", "updatedAt": "2026-01-02T00:00:00Z"]

    var collection: Collection {
        Collection(json: .object(stamp.merging([
            "id": "c1", "userId": "u1", "isPublic": true, "scheme": "server-key", "resharingPolicy": "owner-only",
            "publicToken": "share-token", "publicRole": "viewer", "metadataEncrypted": "ciphertext", "metadataKeyVersion": 2,
            "name": "Coffee", "icon": "Coffee", "role": "owner",
        ]) { $1 }))!
    }

    @Test func keepsWhatTheUserMadeAndDropsShareTokensAndCiphertext() {
        #expect(ExportDocuments.collection(collection) == [
            "id": "c1", "scheme": "server-key", "isPublic": true, "resharingPolicy": "owner-only", "name": "Coffee", "description": .null,
            "icon": "Coffee", "iconPack": .null, "iconColor": .null, "createdAt": "2026-01-01T00:00:00Z",
            "updatedAt": "2026-01-02T00:00:00Z", "archivedAt": .null,
        ])
    }

    @Test func carriesAPrivateCollectionsDecryptedPlaces() {
        var collection = collection
        collection.row["scheme"] = "user-e2ee"
        let point = DecryptedPoint(id: "p1", collectionId: "c1", point: CollectionPoint(json: [
            "externalIds": [:], "name": "Clinic", "lat": 1, "lng": 2, "icon": "Cross", "iconColor": "red",
        ]), createdAt: "2026-01-01T00:00:00Z", updatedAt: "")
        let exported = ExportDocuments.collection(collection, points: [point])
        #expect(exported["points"]?.arrayValue?.first?["name"] == "Clinic")
        #expect(exported["points"]?.arrayValue?.first?["updatedAt"] == "2026-01-01T00:00:00Z")
        #expect(ExportDocuments.collection(collection)["points"] == [])
    }

    @Test func dropsTheOwnerAndTreatsUnknownMembershipAsNone() {
        let bookmark = Bookmark(json: .object(stamp.merging([
            "id": "b1", "externalIds": ["osm": "node/1"], "name": "Café", "lat": 1, "lng": 2, "icon": "Coffee", "iconColor": "amber", "userId": "u1",
        ]) { $1 }))!
        let exported = ExportDocuments.bookmark(bookmark)
        #expect(exported["userId"] == nil)
        #expect(exported["collectionIds"] == [])
        var filed = bookmark
        filed.row["collectionIds"] = ["c2", "c1"]
        #expect(ExportDocuments.bookmark(filed)["collectionIds"] == ["c2", "c1"])
        #expect(ExportDocuments.bookmark(filed, keeping: ["c1"])["collectionIds"] == ["c1"])
    }

    @Test func exportsTheDecryptedBodyNotTheEnvelope() {
        let canvas = SavedCanvas(json: .object(stamp.merging(["id": "cv1", "userId": "u1", "scheme": "user-e2ee", "isPublic": false,
                                                              "bodyEncrypted": "ciphertext", "name": "Ideas"]) { $1 }))!
        let exported = ExportDocuments.canvas(canvas, body: ["layers": []])
        #expect(exported["bodyEncrypted"] == nil)
        #expect(exported["body"] == ["layers": []])
        let route = SavedRoute(json: .object(stamp.merging(["id": "r1", "userId": "u1", "mode": "walking", "scheme": "user-e2ee",
                                                            "isPublic": false, "bodyEncrypted": "ciphertext", "bodyNonce": "nonce"]) { $1 }))!
        #expect(ExportDocuments.route(route, body: ["waypoints": [], "geometry": []])["bodyNonce"] == nil)
    }

    @Test func flagsANameWhoseEnvelopeWouldNotOpen() {
        #expect(ExportDocuments.isNameLocked(metadataEncrypted: "ciphertext", name: nil))
        #expect(!ExportDocuments.isNameLocked(metadataEncrypted: "ciphertext", name: "Walk"))
        #expect(!ExportDocuments.isNameLocked(metadataEncrypted: nil, name: nil))
    }

    @Test func leavesEveryCredentialOutOfTheConfig() {
        #expect(ExportDocuments.withoutCredentials([
            "host": "https://tracker.example.com", "apiKey": "k", "api_key": "k", "accessToken": "t", "clientSecret": "s", "password": "p",
            "nested": ["refreshToken": "r", "units": "km"], "list": [["privateKey": "x", "label": "kept"]],
        ]) == ["host": "https://tracker.example.com", "nested": ["units": "km"], "list": [["label": "kept"]]])
    }

    @Test func keepsWhichCapabilitiesAreOn() {
        let record = ConfiguredIntegration(integrationId: "dawarich", config: ["host": "https://d.example.com", "apiKey": "secret"],
                                           scheme: "user-e2ee", capabilities: [.init(id: "locationHistory", active: true)], id: "i1")
        #expect(ExportDocuments.integration(record, config: nil) == [
            "id": "i1", "integrationId": "dawarich", "scheme": "user-e2ee", "config": ["host": "https://d.example.com"],
            "capabilities": [["id": "locationHistory", "active": true]],
        ])
        #expect(ExportDocuments.integration(record, config: ["url": "https://opened.example.com", "apiToken": "t"])["config"]
            == ["url": "https://opened.example.com"])
    }

    @Test func countsARecordAsPrivateWhenEncryptedOrSealed() {
        #expect(ExportDocuments.isPrivate(scheme: "user-e2ee", metadataEncrypted: nil))
        #expect(ExportDocuments.isPrivate(scheme: "server-key", metadataEncrypted: "ciphertext"))
        #expect(!ExportDocuments.isPrivate(scheme: "server-key", metadataEncrypted: nil))
    }
}
