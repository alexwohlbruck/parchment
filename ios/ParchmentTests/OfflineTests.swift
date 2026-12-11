import Foundation
import GRDB
@testable import Parchment
@testable import ParchmentKit
import Testing

private let midtown = OfflineBounds(west: -74.0, south: 40.74, east: -73.96, north: 40.77)

private func vector(_ id: String, maxzoom: Int = 2, bounds: OfflineBounds? = nil) -> OfflineSource {
    OfflineSource(kind: .vector, tiles: ["https://t/\(id)/{z}/{x}/{y}"], minzoom: 0, maxzoom: maxzoom, bounds: bounds, files: ["https://t/\(id)/style.json"])
}

struct OfflineTileMathTests {
    @Test func findsTheTileUnderAPoint() {
        #expect(TileMath.lngToTileX(-73.9855, 14) == 4824)
        #expect(TileMath.latToTileY(40.758, 14) == 6157)
    }

    @Test func countsEveryTileOfEveryZoom() {
        let counts = TileMath.countTilesByZoom(vector("a"), midtown)
        #expect(counts.map(\.z) == [0, 1, 2])
        #expect(counts.map(\.count) == [1, 1, 1])
    }

    @Test func skipsSourcesWhoseBoundsMissTheArea() {
        #expect(TileMath.countTilesByZoom(vector("a", maxzoom: 14, bounds: OfflineBounds(west: 2, south: 48, east: 3, north: 49)), midtown).isEmpty)
    }

    @Test func fillsTemplatesTheWayMapLibrePicks() {
        #expect(TileMath.tileUrl(["https://a/{z}/{x}/{y}", "https://b/{z}/{x}/{y}"], z: 3, x: 1, y: 2) == "https://b/3/1/2")
        #expect(TileMath.tileUrl(["https://t/{z}/{x}/{-y}.png"], z: 2, x: 1, y: 0) == "https://t/2/1/3.png")
    }

    @Test func onlyEnumeratesZXYTemplates() {
        #expect(TileMath.isEnumerableTemplate("https://t/{z}/{x}/{y}?v=1"))
        #expect(!TileMath.isEnumerableTemplate("https://t/{quadkey}.png"))
        #expect(!TileMath.isEnumerableTemplate("https://t/{bbox-epsg-3857}"))
    }

    @Test func measuresTheWidthAcrossTheMiddle() {
        #expect(abs(TileMath.boundsWidthKm(OfflineBounds(west: -74, south: 40, east: -73, north: 41)) - 85) < 0.5)
    }
}

struct OfflineRegionPlanTests {
    @Test func keepsOnlySourcesThatReachTheAreaOnceEach() {
        let plan = RegionPlan.plan(midtown, options: [
            OfflineLayerOption(id: "a", name: "A", sources: [vector("nyc"), vector("paris", bounds: OfflineBounds(west: 2, south: 48, east: 3, north: 49))],
                               files: ["https://t/index.json"]),
            OfflineLayerOption(id: "b", name: "B", sources: [vector("nyc")], files: ["https://t/index.json"]),
        ])
        #expect(plan.sources.map { $0.tiles[0] } == ["https://t/nyc/{z}/{x}/{y}"])
        #expect(plan.files == ["https://t/index.json", "https://t/nyc/style.json"])
        #expect(plan.total == 5)
        #expect(plan.optionBytes["b"] == 0)
        #expect(plan.optionBytes["a"] == plan.estimatedBytes)
    }

    @Test func growsADeepSampleTowardLowerZooms() {
        #expect(RegionPlan.scaledTileBytes(40_000, maxzoom: 16, z: 16) == 20_000)
        #expect(RegionPlan.scaledTileBytes(40_000, maxzoom: 16, z: 14) == 80_000)
        #expect(RegionPlan.scaledTileBytes(40_000, maxzoom: 16, z: 9) == 500_000)
        #expect(RegionPlan.scaledTileBytes(0, maxzoom: 16, z: 16) == 2_000)
    }

    @Test func isTooLargePastThirtyThousand() {
        let source = OfflineSource(kind: .vector, tiles: ["https://t/{z}/{x}/{y}"], minzoom: 0, maxzoom: 16)
        let city = OfflineBounds(west: -81.5, south: 35, east: -80.5, north: 36)
        #expect(RegionPlan.plan(city, options: [OfflineLayerOption(id: "a", name: "A", sources: [source], files: [])]).isTooLarge)
        let block = OfflineBounds(west: -80.845, south: 35.225, east: -80.84, north: 35.23)
        #expect(!RegionPlan.plan(block, options: [OfflineLayerOption(id: "a", name: "A", sources: [source], files: [])]).isTooLarge)
    }
}

struct OfflineLayerOptionsTests {
    private let base = LayerOptions.Inputs(
        styleSources: [
            "basemap": .init(type: "vector", tiles: ["https://api/proxy/barrelman/basemap/{z}/{x}/{y}"]),
            "dem": .init(type: "raster-dem", tiles: ["https://dem/{z}/{x}/{y}.webp"]),
            "portolan-nyc": .init(type: "vector", tiles: ["https://api/proxy/portolan/nyc/{z}/{x}/{y}.mvt"]),
        ],
        glyphs: "https://app/fonts/{fontstack}/{range}.pbf", sprite: "https://app/sprites/parchment",
        fontstacks: ["Geist Regular"], layers: [], groups: []
    )

    @Test func capsZoomsByKind() {
        #expect(LayerOptions.offlineSource(.init(type: "vector", tiles: ["https://t/{z}/{x}/{y}"]))?.maxzoom == 14)
        #expect(LayerOptions.offlineSource(.init(type: "raster-dem", tiles: ["https://t/{z}/{x}/{y}"], maxzoom: 15))?.maxzoom == 12)
    }

    @Test func refusesHostsThatForbidBulkSavingAndUntiledSources() {
        #expect(LayerOptions.offlineSource(.init(type: "raster", tiles: ["https://tile.openstreetmap.org/{z}/{x}/{y}.png"])) == nil)
        #expect(LayerOptions.offlineSource(.init(type: "raster", tiles: ["https://api.test/proxy/esri/world-imagery/{z}/{y}/{x}"])) == nil)
        #expect(LayerOptions.offlineSource(.init(type: "geojson")) == nil)
        #expect(LayerOptions.offlineSource(.init(type: "vector")) == nil)
    }

    @Test func alwaysOffersTheBasemapWithItsFilesAndTerrainSeparately() throws {
        let options = LayerOptions.build(base)
        let basemap = try #require(options.first { $0.id == LayerOptions.basemapId })
        #expect(basemap.required)
        #expect(basemap.sources.map { $0.tiles[0] } == ["https://api/proxy/barrelman/basemap/{z}/{x}/{y}"])
        #expect(basemap.files.contains("https://app/sprites/parchment@2x.png"))
        #expect(basemap.files.contains("https://app/fonts/Geist Regular/0-255.pbf"))
        #expect(basemap.files.count == 4 + LayerOptions.glyphRanges.count)
        #expect(options.first { $0.id == LayerOptions.terrainId }?.sources.first?.kind == .rasterDem)
    }

    @Test func groupsLayersUnderTheirTopLevelGroupAndLeavesTheirSourcesToThem() {
        var input = base
        input.styleSources["cycle"] = .init(type: "vector", tiles: ["https://api/proxy/barrelman/cycle/{z}/{x}/{y}"])
        input.groups = [.init(id: "g", name: "Cycling", icon: "Bike"), .init(id: "g2", name: "Sub", parentGroupId: "g")]
        input.layers = [
            .init(id: "l1", name: "Lanes", groupId: "g2", showInLayerSelector: true, source: .string("cycle")),
            .init(id: "l2", name: "Empty", groupId: nil, showInLayerSelector: true, source: .string("missing")),
        ]
        let options = LayerOptions.build(input)
        #expect(options.map(\.id) == [LayerOptions.basemapId, LayerOptions.terrainId, "g"])
        #expect(options.last?.sources.map { $0.tiles[0] } == ["https://api/proxy/barrelman/cycle/{z}/{x}/{y}"])
        #expect(options.first?.sources.count == 1)
    }

    @Test func addsTheTransitPyramidsToATransitGroup() throws {
        var input = base
        input.styleSources["portolan-nyc"] = .init(type: "vector", tiles: ["https://api/proxy/portolan/nyc/{z}/{x}/{y}.mvt"])
        input.portolan = .init(base: "https://api/proxy/portolan", feeds: [PortolanIndexEntry(feed: "nyc", bounds: [-75, 40, -73, 41], maxzoom: 15),
                                                                           PortolanIndexEntry(feed: "mta-bus", maxzoom: 14)],
                               merged: [MergedTier(tier: "_local", feeds: ["mta-bus"], maxzoom: 13, version: "3")])
        input.groups = [.init(id: "transit", name: "Transit")]
        input.layers = [.init(id: "t", name: "Lines", groupId: "transit", showInLayerSelector: true, isTransit: true)]
        let options = LayerOptions.build(input)
        let transit = try #require(options.first { $0.id == "transit" })
        #expect(transit.sources.map { $0.tiles[0] } == [
            PortolanMounts.tiles(proxyBase: "https://api/proxy/portolan", feed: "_local", version: "3"),
            PortolanMounts.tiles(proxyBase: "https://api/proxy/portolan", feed: "nyc"),
        ])
        #expect(transit.sources[1].files == ["https://api/proxy/portolan/nyc/style.json"])
        #expect(transit.sources[1].bounds == OfflineBounds(west: -75, south: 40, east: -73, north: 41))
        #expect(transit.files == ["https://api/proxy/portolan/index.json"])
        #expect(options.first?.sources.count == 1)
    }

    @Test func readsFontStacksTheWayTheEngineAsksForThem() {
        let layers: [JSONValue] = [
            .object(["layout": .object(["text-font": .array([.string("Geist Regular"), .string("Noto Sans Regular")])])]),
            .object(["layout": .object(["text-font": .array([.string("literal"), .array([.string("Geist Bold")])])])]),
        ]
        #expect(LayerOptions.fontstacks(styleLayers: layers) == ["Geist Regular,Noto Sans Regular", "Geist Bold"])
    }
}

struct OfflineSmallLibTests {
    @Test func keepsAnAreaThroughItsLastDay() {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(identifier: "America/New_York")!
        let evening = calendar.date(from: DateComponents(year: 2026, month: 11, day: 22, hour: 23, minute: 30))!
        #expect(!KeepUntil.isExpired("2026-11-22", now: evening, calendar: calendar))
        #expect(KeepUntil.isExpired("2026-11-21", now: evening, calendar: calendar))
        #expect(!KeepUntil.isExpired(nil, now: evening, calendar: calendar))
        #expect(KeepUntil.localDay(KeepUntil.addDays(evening, 10, calendar: calendar), calendar: calendar) == "2026-12-02")
    }

    @Test func buildsPackageURLsToFiveDecimals() {
        #expect(OfflinePackages.url(server: "https://api.test", kind: .places, bounds: OfflineBounds(west: -80.857, south: 35.215, east: -80.83, north: 35.237))
            == "https://api.test/offline/places?bbox=-80.85700,35.21500,-80.83000,35.23700")
    }

    @Test func formatsBytesInDecimalSteps() {
        let us = Locale(identifier: "en_US")
        #expect(FormatBytes.format(950, locale: us) == "950 byte")
        #expect(FormatBytes.format(1_500, locale: us) == "2 kB")
        #expect(FormatBytes.format(4_560_000, locale: us) == "4.6 MB")
        #expect(FormatBytes.format(48_300_000, locale: us) == "48 MB")
        #expect(FormatBytes.format(1_250_000_000, locale: us) == "1.3 GB")
    }

    @Test func savesTimetableDatesThroughTheThirteenthDayOn() {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(identifier: "UTC")!
        let saved = calendar.date(from: DateComponents(year: 2026, month: 12, day: 8, hour: 9))!
        #expect(OfflinePackages.timetableDates(savedAt: saved, calendar: calendar).until == "2026-12-21")
    }
}

struct OfflineRegionStyleTests {
    private let origins = ["https://map.parchment.app"]

    @Test func splitsSourcesIntoPacksByTheirZooms() {
        let raster = OfflineSource(kind: .raster, tiles: ["https://r/{z}/{x}/{y}.png"], minzoom: 0, maxzoom: 16, tileSize: 256)
        let dem = OfflineSource(kind: .rasterDem, tiles: ["https://dem/{z}/{x}/{y}.webp"], minzoom: 0, maxzoom: 12)
        let relief = OfflineSource(kind: .raster, tiles: ["https://map.parchment.app/globe/v2/relief/{z}/{x}/{y}.webp"], minzoom: 0, maxzoom: 4)
        let split = RegionStyle.split([vector("a"), raster, dem, relief], bundledOrigins: origins)
        #expect(split[.tiles]?.map { $0.tiles[0] } == ["https://t/a/{z}/{x}/{y}"])
        #expect(split[.raster] == [raster])
        #expect(split[.terrain] == [dem])
        #expect(OfflinePart.tiles.zooms == 0...16 && OfflinePart.terrain.zooms == 0...12 && OfflinePart.raster.zooms == 0...15)
    }

    @Test func writesOnlyItsSourcesWithTheirZooms() throws {
        var source = vector("detail", maxzoom: 16)
        source.styleMaxzoom = 17
        let style = RegionStyle.json(area: "a1", part: .tiles, sources: [source])
        #expect(style["sprite"] == nil && style["glyphs"] == nil)
        let sources = try #require(style["sources"] as? [String: [String: Any]])
        #expect(sources.count == 1)
        #expect(sources["s0"]?["tiles"] as? [String] == ["https://t/detail/{z}/{x}/{y}"])
        #expect(sources["s0"]?["maxzoom"] as? Int == 17)
        #expect((style["layers"] as? [Any])?.isEmpty == true)
    }

    @Test func answersSavedGlyphsOnlyForTheWebOrigins() throws {
        let file = OfflineGlyphs.root.appending(path: "Test Font").appending(path: "1024-1279.pbf")
        try OfflineFiles.write(Data([1]), to: file)
        defer { OfflineFiles.remove(OfflineGlyphs.root.appending(path: "Test Font")) }
        let origins = [URL(string: "https://map.parchment.app")!]
        #expect(OfflineGlyphs.localFile(for: URL(string: "https://map.parchment.app/fonts/Test%20Font/1024-1279.pbf")!, origins: origins) == file)
        #expect(OfflineGlyphs.localFile(for: URL(string: "https://evil.example/fonts/Test%20Font/1024-1279.pbf")!, origins: origins) == nil)
        #expect(OfflineGlyphs.localFile(for: URL(string: "https://map.parchment.app/fonts/Test%20Font/0-255.pbf")!, origins: origins) == nil)
    }

    @Test func parsesItsOwnURLs() throws {
        let url = RegionStyle.url(area: "abc", part: .terrain)
        #expect(url.absoluteString == "https://offline.parchment.invalid/abc/terrain.json")
        let parsed = try #require(RegionStyle.parse(url))
        #expect(parsed.area == "abc" && parsed.part == .terrain)
        #expect(RegionStyle.parse(URL(string: "https://example.com/abc/terrain.json")!) == nil)
    }

    /// The map finds a saved tile only when it asks for the byte-identical URL.
    @Test @MainActor func everySavedTemplateIsOneTheMapAsksFor() throws {
        let server = URL(string: "https://api.parchment.app")!
        let styles = BasemapStyleService.shared
        let inputs = try #require(OfflineMapSources.shared.inputs(server: server, settings: .shared, layers: LayersStore()))
        let options = LayerOptions.build(inputs)
        var variant = MapSettingsStore.shared.variant(.light)
        variant.basemap = .standard
        let selection = BasemapSelection(variant: variant, server: server, projection: .mercator)
        let runtime = [styles.style(for: selection, decks: false), styles.style(for: selection, decks: true)].compactMap { $0 }.joined()
        let controls = try #require(styles.deckControls())
        let added = (styles.terrainControls()?.source.tiles ?? [])
            + [StylePlaceholders.substitute(tiles: controls.tunnels.tiles, url: StylePlaceholders.tilesURL(server: server))]
        let encoder = JSONEncoder()
        encoder.outputFormatting = .withoutEscapingSlashes
        let templates = options.flatMap(\.sources).flatMap(\.tiles)
        #expect(templates.count > 3)
        for template in templates {
            let quoted = String(decoding: try encoder.encode(template), as: UTF8.self)
            #expect(runtime.contains(quoted) || added.contains(template), "\(template)")
        }
    }
}

struct OfflineProgressTests {
    private func pack(_ part: OfflinePart, _ completed: Int, _ expected: Int, precise: Bool = true, complete: Bool = false, failed: Bool = false) -> OfflineProgress.Pack {
        OfflineProgress.Pack(part: part, completed: completed, expected: expected, precise: precise, bytes: completed * 10, complete: complete, failed: failed)
    }

    @Test func usesThePlanUntilTheEngineKnowsItsCount() {
        let summary = OfflineProgress.summarize(packs: [pack(.tiles, 10, 20, precise: false)], planned: [.tiles: 100], packages: [.saved(bytes: 5)])
        #expect(summary.saved == 11)
        #expect(summary.bytes == 105)
        #expect(summary.percent == 10)
        let precise = OfflineProgress.summarize(packs: [pack(.tiles, 10, 20)], planned: [.tiles: 100], packages: [])
        #expect(precise.percent == 50)
    }

    @Test func holdsAtNinetyNineUntilEveryPartIsComplete() {
        let tilesDone = OfflineProgress.summarize(packs: [pack(.tiles, 20, 20, complete: true)], planned: [:], packages: [.pending, .saved(bytes: 1)])
        #expect(tilesDone.percent <= 99)
        #expect(!tilesDone.complete)
        let all = OfflineProgress.summarize(packs: [pack(.tiles, 20, 20, complete: true)], planned: [:], packages: [.saved(bytes: 1)])
        #expect(all.complete && all.percent == 100)
        #expect(OfflineProgress.status(all, paused: false) == .ready)
    }

    @Test func failsOnlyOnceEveryPartHasStopped() {
        let running = OfflineProgress.summarize(packs: [pack(.tiles, 5, 20)], planned: [:], packages: [.failed])
        #expect(!running.hasFailed)
        #expect(OfflineProgress.status(running, paused: false) == .downloading)
        let stopped = OfflineProgress.summarize(packs: [pack(.tiles, 20, 20, complete: true), pack(.terrain, 1, 9, failed: true)], planned: [:],
                                                packages: [.failed, .saved(bytes: 1)])
        #expect(stopped.hasFailed && stopped.failed == 2)
        #expect(OfflineProgress.status(stopped, paused: false) == .failed)
        #expect(OfflineProgress.status(stopped, paused: true) == .paused)
    }

    @Test func countsAPackFailedAfterTwoMinutesWithoutProgressWhileOnline() {
        let start = Date(timeIntervalSince1970: 1_000)
        let error = start.addingTimeInterval(10)
        #expect(!OfflineProgress.isFailed(lastError: error, lastProgress: start, now: start.addingTimeInterval(100), online: true))
        #expect(OfflineProgress.isFailed(lastError: error, lastProgress: start, now: start.addingTimeInterval(121), online: true))
        #expect(!OfflineProgress.isFailed(lastError: error, lastProgress: start, now: start.addingTimeInterval(500), online: false))
        #expect(!OfflineProgress.isFailed(lastError: start, lastProgress: error, now: start.addingTimeInterval(500), online: true))
        #expect(!OfflineProgress.isFailed(lastError: nil, lastProgress: start, now: start.addingTimeInterval(500), online: true))
    }
}

struct OfflineStorageTests {
    @Test func aVersionOneDeviceDatabaseGainsTheAreasTableWithItsRows() throws {
        let url = temporaryPaths().device
        try FileManager.default.createDirectory(at: url.deletingLastPathComponent(), withIntermediateDirectories: true)
        let fixture = try DatabaseQueue(path: url.path)
        try fixture.write { db in
            for statement in DeviceSchema.v1 { try db.execute(sql: statement) }
            try db.execute(sql: "CREATE TABLE grdb_migrations (identifier TEXT NOT NULL PRIMARY KEY)")
            try db.execute(sql: "INSERT INTO grdb_migrations VALUES ('v1')")
            try db.execute(sql: "INSERT INTO meta VALUES ('k', 'v')")
        }
        try fixture.close()
        let pool = try AppDatabase.open(at: url, migrator: DeviceSchema.migrator)
        #expect(try pool.read { try String.fetchOne($0, sql: "SELECT value FROM meta") } == "v")
        #expect(try pool.read { try Int.fetchOne($0, sql: "SELECT COUNT(*) FROM offline_regions") } == 0)
    }

    @Test func keepsFieldsThisBuildDoesNotKnow() async throws {
        let pool = try AppDatabase.open(at: temporaryPaths().device, migrator: DeviceSchema.migrator)
        let repository = OfflineRegionRepository(pool: pool)
        var region = OfflineRegion(id: "a", server: "https://api.test", name: "Uptown", bounds: midtown, layers: [], parts: [.tiles],
                                   packages: nil, keepUntil: "2027-01-01", status: .downloading, total: 10, saved: 0, failed: 0, bytes: 0,
                                   createdAt: "2026-12-01T00:00:00Z", updatedAt: "2026-12-01T00:00:00Z")
        await repository.save(region)
        try await pool.write { db in
            try db.execute(sql: #"UPDATE offline_regions SET row = json_set(row, '$.future', 'kept')"#)
        }
        region.name = "Downtown"
        region.keepUntil = nil
        await repository.save(region)
        let row = try await pool.read { try String.fetchOne($0, sql: "SELECT row FROM offline_regions") }
        let json = try JSONValue(text: try #require(row))
        #expect(json["future"]?.stringValue == "kept")
        #expect(json["name"]?.stringValue == "Downtown")
        #expect(json["keepUntil"] == nil)
        #expect(await repository.all().first?.name == "Downtown")
    }
}
