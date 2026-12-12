import CoreGraphics
import Foundation
import Testing
@testable import ParchmentKit

/// `pack.pmtiles` is written by `scripts/pmtiles-fixture.ts` and shared with Wear OS's reader tests: each tile holds its
/// own `z/x/y`.
private let fixture = URL(fileURLWithPath: #filePath)
    .deletingLastPathComponent().deletingLastPathComponent().deletingLastPathComponent()
    .appending(path: "android/core/src/test/resources/pmtiles/pack.pmtiles")

@Suite struct PMTilesReaderTests {
    @Test func numbersTilesAsPMTilesDoes() {
        #expect(PMTilesReader.tileId(TileID(z: 0, x: 0, y: 0)) == 0)
        #expect([(0, 0), (0, 1), (1, 1), (1, 0)].map { PMTilesReader.tileId(TileID(z: 1, x: $0.0, y: $0.1)) } == [1, 2, 3, 4])
        #expect(PMTilesReader.tileId(TileID(z: 2, x: 0, y: 0)) == 5)
        #expect(PMTilesReader.tileId(TileID(z: 12, x: 3423, y: 1763)) == 19_078_479)
    }

    @Test func readsTilesFromTheRootAndFromLeaves() throws {
        let reader = try PMTilesReader(url: fixture)
        for (z, x, y) in [(0, 0, 0), (12, 1128, 1622), (14, 4512, 6488), (14, 4547, 6520), (14, 4581, 6559)] {
            #expect(reader.tile(TileID(z: z, x: x, y: y)) == Data("\(z)/\(x)/\(y)".utf8))
        }
    }

    @Test func answersNilForTilesItDoesNotHold() throws {
        let reader = try PMTilesReader(url: fixture)
        #expect(reader.tile(TileID(z: 14, x: 4582, y: 6488)) == nil)
        #expect(reader.tile(TileID(z: 13, x: 2256, y: 3244)) == nil)
        #expect(reader.tile(TileID(z: 15, x: 9024, y: 12976)) == nil)
    }

    @Test func readsTheHeader() throws {
        let reader = try PMTilesReader(url: fixture)
        #expect(reader.minZoom == 0)
        #expect(reader.maxZoom == 14)
        #expect(reader.tileType == 4)
        #expect(reader.bounds.overlaps(TileID(z: 14, x: 4547, y: 6520)))
        #expect(!reader.bounds.overlaps(TileID(z: 14, x: 4000, y: 6000)))
    }

    @Test func refusesAFileThatIsNotAPack() throws {
        let file = FileManager.default.temporaryDirectory.appending(path: "not-a-pack-\(UUID().uuidString)")
        try Data("hello, not a pack at all".utf8).write(to: file)
        defer { try? FileManager.default.removeItem(at: file) }
        #expect(throws: PMTilesReader.ReadError.self) { try PMTilesReader(url: file) }
    }

    @Test func theOfflineSourceReadsPacksThenTheCorridor() throws {
        let corridor = FileManager.default.temporaryDirectory.appending(path: "corridor-\(UUID().uuidString)")
        defer { try? FileManager.default.removeItem(at: corridor) }
        let source = OfflineTileSource(corridor: corridor)
        let reader = try PMTilesReader(url: fixture)
        source.use([.init(id: "p", bounds: reader.bounds, variant: "watch-dark", scale: 2, version: "v1", file: fixture)])
        let inPack = TileID(z: 14, x: 4547, y: 6520)
        #expect(source.tile(inPack, variant: "watch-dark", scale: 2)?.packId == "p")
        #expect(source.tile(inPack, variant: "watch-light", scale: 2) == nil)
        let outside = TileID(z: 16, x: 1, y: 1)
        source.writeCorridor(Data([1, 2]), tile: outside, variant: "watch-dark", scale: 2, version: "v2")
        let hit = try #require(source.tile(outside, variant: "watch-dark", scale: 2))
        #expect(hit.data == Data([1, 2]))
        #expect(hit.version == "v2")
        source.clearCorridor()
        #expect(source.tile(outside, variant: "watch-dark", scale: 2) == nil)
    }
}

@Suite struct OfflinePacksTests {
    @Test func savesTheScreenPlusTwoKilometres() {
        let camera = MapCamera(center: Coordinates(lat: 35.227, lng: -80.843), zoom: 15)
        let viewport = CGSize(width: 200, height: 240)
        let bounds = OfflinePacks.saveAreaBounds(camera, viewport: viewport)
        let screen = OfflinePacks.saveAreaBounds(camera, viewport: viewport, margin: 0)
        #expect(bounds.contains(camera.center))
        #expect(bounds.encloses(screen))
        #expect(abs((bounds.north - screen.north) * 111_320 - 2_000) < 1)
        #expect(abs((screen.west - bounds.west) * 111_320 * cos(35.227 * .pi / 180) - 2_000) < 30)
    }

    @Test func theCorridorFollowsTheRouteFromItsStart() throws {
        let start = Coordinates(lat: 35.2271, lng: -80.8431), end = Coordinates(lat: 35.2371, lng: -80.8331)
        let tiles = try #require(OfflinePacks.corridorTiles([start, end]))
        for point in [start, end] {
            let unit = WebMercator.unit(point)
            #expect(tiles.contains(TileID(z: 16, x: Int(unit.x * 65536), y: Int(unit.y * 65536))))
        }
        #expect(tiles.first?.z == 13)
        #expect(tiles.count < 200)
        #expect(OfflinePacks.corridorTiles([Coordinates(lat: 35, lng: -81), Coordinates(lat: 36, lng: -79)], limit: 100) == nil)
    }

    @Test func refreshesAnOlderPackAfterSixtyDays() {
        let now = Date(timeIntervalSince1970: 1_800_000_000)
        #expect(OfflinePacks.needsRefresh(packVersion: "v1", current: "v2", downloadedAt: now.addingTimeInterval(-61 * 86_400), now: now))
        #expect(!OfflinePacks.needsRefresh(packVersion: "v1", current: "v2", downloadedAt: now.addingTimeInterval(-59 * 86_400), now: now))
        #expect(!OfflinePacks.needsRefresh(packVersion: "v2", current: "v2", downloadedAt: .distantPast, now: now))
        #expect(!OfflinePacks.needsRefresh(packVersion: "v1", current: nil, downloadedAt: .distantPast, now: now))
    }

    @Test func evictsTheOldestUnusedPastTheCap() {
        let day = 86_400.0
        let packs = [
            OfflinePacks.Stored(id: "a", bytes: 400, usedAt: Date(timeIntervalSince1970: 3 * day)),
            OfflinePacks.Stored(id: "b", bytes: 400, usedAt: Date(timeIntervalSince1970: 1 * day)),
            OfflinePacks.Stored(id: "c", bytes: 100, usedAt: Date(timeIntervalSince1970: 2 * day)),
        ]
        #expect(OfflinePacks.toEvict(packs, incoming: 100, cap: 1_000).isEmpty)
        #expect(OfflinePacks.toEvict(packs, incoming: 300, cap: 1_000) == ["b"])
        #expect(OfflinePacks.toEvict(packs, incoming: 600, cap: 1_000, keep: "b") == ["c", "a"])
    }
}

@Suite struct OfflineAreaTests {
    private let box = GeoBounds(west: -80.9, south: 35.2, east: -80.8, north: 35.3)

    @Test func followsThePhonesList() {
        let mine = OfflineArea(id: "w1", name: "Mine", bounds: box, source: .watch)
        let kept = OfflineArea(id: "phone-a", name: "Old name", bounds: box, source: .phone, stage: .ready, packId: "p1")
        let moved = OfflineArea(id: "phone-b", name: "B", bounds: box, source: .phone, stage: .ready, packId: "p2")
        let dropped = OfflineArea(id: "phone-c", name: "C", bounds: box, source: .phone, stage: .ready, packId: "p3")
        let elsewhere = GeoBounds(west: -81, south: 35, east: -80.9, north: 35.1)
        let (areas, removed) = OfflineAreaSync.merge([mine, kept, moved, dropped], phone: [
            WatchOfflineArea(id: "a", name: "Uptown", bounds: box),
            WatchOfflineArea(id: "b", name: "B", bounds: elsewhere),
            WatchOfflineArea(id: "d", name: "New", bounds: box),
        ])
        #expect(areas.map(\.id) == ["w1", "phone-a", "phone-b", "phone-d"])
        #expect(removed.map(\.id) == ["phone-c"])
        #expect(areas[1].name == "Uptown" && areas[1].packId == "p1")
        #expect(areas[2].packId == nil && areas[2].stage == .requesting && areas[2].bounds == elsewhere)
        #expect(areas[3].source == .phone)
    }

    @Test func statusReadsAsTheOfflinePageShowsIt() {
        let us = Locale(identifier: "en_US")
        var area = OfflineArea(id: "a", name: "A", bounds: box, source: .watch, stage: .ready, bytes: 9_000_000)
        #expect(OfflineAreaText.status(area, downloadStarted: false, charging: false, locale: us) == "\(t("watch.offline.ready")) · 9 MB")
        area.stage = .downloading(0.2)
        #expect(OfflineAreaText.status(area, downloadStarted: true, charging: false, locale: us).contains("60"))
        #expect(OfflineAreaText.status(area, downloadStarted: false, charging: false, locale: us) == t("watch.offline.waitingCharge"))
        #expect(OfflineAreaText.status(area, downloadStarted: false, charging: true, locale: us) == t("watch.offline.waitingWifi"))
        area.stage = .rendering(0.5)
        #expect(OfflineAreaText.status(area, downloadStarted: false, charging: true, locale: us).contains("25"))
        #expect(OfflineAreaText.storage(9_000_000, locale: us).contains("9 MB"))
        #expect(OfflineAreaText.storage(9_000_000, locale: us).contains("1 GB"))
    }
}
