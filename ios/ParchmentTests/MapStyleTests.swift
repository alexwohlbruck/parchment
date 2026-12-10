import Foundation
@testable import Parchment
@testable import ParchmentKit
import Testing

struct StyleVariantTests {
    @Test func keysMatchTheExport() {
        let variant = StyleVariant(mapStyle: "charlotte", flavor: .dark, poiStyle: .badge, hdRoads: false)
        #expect(variant.key == "charlotte-dark-badge-sd")
        #expect(variant.spriteKey == "charlotte-dark")
        #expect(MapSettingsStore(defaults: ephemeralDefaults()).variant(.light).key == "charlotte-light-badge-hd")
    }
}

struct StylePlaceholderTests {
    let tiles = StylePlaceholders.tilesURL(server: URL(string: "https://api.parchment.app")!)
    let assets = URL(string: "https://map.parchment.app")!

    @Test func fillsInTheServerAndWebOrigin() {
        let style = #"{"glyphs":"{{assets}}/fonts/{fontstack}/{range}.pbf","tiles":["{{tiles}}/basemap/{z}/{x}/{y}?v=1"]}"#
        let filled = StylePlaceholders.substitute(style, tiles: tiles, assets: assets)
        #expect(filled == #"{"glyphs":"https://map.parchment.app/fonts/{fontstack}/{range}.pbf","tiles":["https://api.parchment.app/proxy/barrelman/basemap/{z}/{x}/{y}?v=1"]}"#)
    }

    @Test func readsLocalArchivesFromDisk() {
        let style = #"{"url":"pmtiles://{{assets}}/styles/v1/globe.abc.pmtiles"}"#
        let local = StylePlaceholders.substitute(style, tiles: tiles, assets: assets) { path in
            path == "styles/v1/globe.abc.pmtiles" ? URL(filePath: "/app/basemap/\(path)") : nil
        }
        #expect(local == #"{"url":"pmtiles://file:///app/basemap/styles/v1/globe.abc.pmtiles"}"#)
        let remote = StylePlaceholders.substitute(style, tiles: tiles, assets: assets)
        #expect(remote == #"{"url":"pmtiles://https://map.parchment.app/styles/v1/globe.abc.pmtiles"}"#)
    }

    @Test func addsTheProjection() {
        #expect(MapProjection.globe.applied(to: #"{"version":8}"#) == #"{"projection":{"type":"globe"},"version":8}"#)
    }

    @Test func customServersUseProductionAssets() {
        #expect(ServerPreset.webOrigin(for: URL(string: "http://localhost:5000")!) == URL(string: "http://localhost:5173")!)
        #expect(ServerPreset.webOrigin(for: URL(string: "https://maps.example.com")!) == assets)
    }
}

struct StyleManifestTests {
    @Test func listsEveryFileAVariantLoads() throws {
        let manifest = try StyleManifest.parse(Data(manifestJSON().utf8))
        let variant = StyleVariant(mapStyle: "charlotte", flavor: .light, poiStyle: .badge, hdRoads: true)
        #expect(manifest.files(for: variant) == [
            "charlotte-light-badge-hd.1.json",
            "sprite-charlotte-light.2.json", "sprite-charlotte-light.2.png",
            "sprite-charlotte-light.2@2x.json", "sprite-charlotte-light.2@2x.png",
            "globe.3.pmtiles", "layer-groups.4.json",
        ])
        #expect(manifest.files(for: StyleVariant(mapStyle: "chart", flavor: .light, poiStyle: .badge, hdRoads: true)) == nil)
    }

    @Test func rejectsOtherSchemasAndPages() {
        #expect(throws: StyleManifest.ParseError.unsupportedSchema(2)) {
            try StyleManifest.parse(Data(manifestJSON(schema: 2).utf8))
        }
        #expect(throws: (any Error).self) { try StyleManifest.parse(Data("<!DOCTYPE html>".utf8)) }
    }
}

struct LayerGroupTests {
    let groups = LayerGroups(
        labels: ["poi": ["POI", "Housenumber"], "roadLabels": ["Road labels"]],
        basemap: ["poi": ["POI", "Housenumber"], "cycling": ["Path (cycling)"]],
        indoor: ["Indoor rooms"]
    )

    @Test func appliesTheDefaults() {
        let visibility = groups.visibility(
            labels: ["poi": true, "roadLabels": true],
            basemap: LayerGroups.defaultBasemapGroups,
            indoor: true
        )
        #expect(visibility == ["POI": true, "Housenumber": true, "Road labels": true, "Path (cycling)": false, "Indoor rooms": true])
    }

    @Test func anyHiddenGroupHidesASharedLayer() {
        let visibility = groups.visibility(labels: ["poi": true], basemap: ["poi": false], indoor: false)
        #expect(visibility["POI"] == false)
        #expect(visibility["Indoor rooms"] == false)
    }
}

struct MapCameraTests {
    @Test func parsesTheLaunchArgument() {
        #expect(MapCamera(argument: "35.2271,-80.8431,15") == MapCamera(latitude: 35.2271, longitude: -80.8431, zoom: 15))
        #expect(MapCamera(argument: "1,2,3,90,45") == MapCamera(latitude: 1, longitude: 2, zoom: 3, bearing: 90, pitch: 45))
        #expect(MapCamera(argument: "1,2") == nil)
        #expect(MapCamera(argument: "1,2,3,4") == nil)
        #expect(MapCamera(argument: "1,x,3") == nil)
    }
}

@MainActor
struct BasemapRefreshTests {
    let origin = URL(string: "https://map.example.com")!
    let variant = StyleVariant(mapStyle: "charlotte", flavor: .light, poiStyle: .badge, hdRoads: true)

    private func temporaryDirectory() -> URL {
        let url = FileManager.default.temporaryDirectory.appending(path: "basemap-\(UUID().uuidString)")
        try? FileManager.default.createDirectory(at: url, withIntermediateDirectories: true)
        return url
    }

    private func service(_ cache: BasemapCache, replying reply: @escaping (URLRequest) -> StubServer.Reply) -> (BasemapStyleService, StubServer.Stub) {
        let (session, stub) = StubServer.session(answering: reply)
        return (BasemapStyleService(cache: cache, session: session), stub)
    }

    @Test func downloadsTheVariantThenSwapsTheManifest() async throws {
        let cache = BasemapCache(root: temporaryDirectory(), bundled: nil)
        let (styles, stub) = service(cache) { request in
            request.url!.lastPathComponent == "manifest.json"
                ? .init(json: manifestJSON(), headers: ["ETag": "\"v1\""])
                : .init(json: "{}")
        }
        try await styles.update(variant: variant, origin: origin)

        #expect(cache.cachedManifest?.commit == "abc")
        #expect(cache.etag == "\"v1\"")
        #expect(cache.file { $0.styles[variant.key] } != nil)
        #expect(stub.requests.count == 8)
    }

    @Test func sendsTheETagAndSkipsAnUnchangedManifest() async throws {
        let cache = BasemapCache(root: temporaryDirectory(), bundled: nil)
        let (first, _) = service(cache) { request in
            request.url!.lastPathComponent == "manifest.json" ? .init(json: manifestJSON(), headers: ["ETag": "\"v1\""]) : .init(json: "{}")
        }
        try await first.update(variant: variant, origin: origin)

        let (second, stub) = service(cache) { _ in .init(status: 304) }
        try await second.update(variant: variant, origin: origin)
        #expect(stub.requests.count == 1)
        #expect(stub.requests[0].value(forHTTPHeaderField: "If-None-Match") == "\"v1\"")
    }

    @Test func keepsTheCurrentCopyWhenTheManifestIsMissing() async throws {
        let cache = BasemapCache(root: temporaryDirectory(), bundled: nil)
        for reply in [StubServer.Reply(status: 404), StubServer.Reply(json: "<!DOCTYPE html>")] {
            let (styles, _) = service(cache) { _ in reply }
            try await styles.update(variant: variant, origin: origin)
            #expect(cache.cachedManifest == nil)
        }
    }

    @Test func prefersTheCacheOverTheBundle() throws {
        let bundle = temporaryDirectory()
        let styles = bundle.appending(path: "styles/v1")
        try FileManager.default.createDirectory(at: styles, withIntermediateDirectories: true)
        try Data("bundled".utf8).write(to: styles.appending(path: "fonts.pbf"))
        let cache = BasemapCache(root: temporaryDirectory(), bundled: bundle)
        #expect(cache.exportFile("fonts.pbf") == styles.appending(path: "fonts.pbf"))
        #expect(cache.localFile(for: URL(string: "https://map.parchment.app/styles/v1/fonts.pbf")!, origins: [URL(string: "https://map.parchment.app")!]) != nil)
        #expect(cache.localFile(for: URL(string: "https://api.parchment.app/styles/v1/fonts.pbf")!, origins: [URL(string: "https://map.parchment.app")!]) == nil)

        let download = temporaryDirectory().appending(path: "download")
        try Data("cached".utf8).write(to: download)
        try cache.commit(manifest: nil, etag: nil, downloads: ["fonts.pbf": download])
        #expect(try String(contentsOf: cache.exportFile("fonts.pbf")!, encoding: .utf8) == "cached")
    }
}

private func manifestJSON(schema: Int = 1) -> String {
    """
    {"schema":\(schema),"commit":"abc",
     "styles":{"charlotte-light-badge-hd":"charlotte-light-badge-hd.1.json"},
     "sprites":{"charlotte-light":"sprite-charlotte-light.2"},
     "files":{"globe.pmtiles":"globe.3.pmtiles","layer-groups.json":"layer-groups.4.json"}}
    """
}
