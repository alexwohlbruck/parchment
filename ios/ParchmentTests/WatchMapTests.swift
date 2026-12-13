import CoreGraphics
import Foundation
import Testing
@testable import ParchmentKit

private let grandCentral = Coordinates(lat: 40.7527, lng: -73.9772)
/// A 46 mm watch's screen in points.
private let watch = CGSize(width: 208, height: 248)

private func close(_ a: Double, _ b: Double, _ tolerance: Double = 1e-6) -> Bool { abs(a - b) <= tolerance }
private func close(_ a: CGPoint, _ b: CGPoint, _ tolerance: Double = 1e-6) -> Bool { close(a.x, b.x, tolerance) && close(a.y, b.y, tolerance) }

@Suite struct WatchWebMercatorTests {
    @Test func roundTripsCoordinates() {
        for place in [grandCentral, Coordinates(lat: -33.8568, lng: 151.2153), Coordinates(lat: 0, lng: 0), Coordinates(lat: 64.1, lng: -21.9)] {
            let back = WebMercator.coordinates(WebMercator.unit(place))
            #expect(close(back.lat, place.lat, 1e-9) && close(back.lng, place.lng, 1e-9))
        }
    }

    @Test func findsTheSlippyMapTile() {
        let unit = WebMercator.unit(grandCentral)
        #expect(Int(unit.x * 32768) == 9650)
        #expect(Int(unit.y * 32768) == 12315)
    }

    @Test func clampsThePoles() {
        #expect(close(WebMercator.unit(Coordinates(lat: 90, lng: 0)).y, 0, 1e-9))
        #expect(close(WebMercator.unit(Coordinates(lat: -90, lng: 0)).y, 1, 1e-9))
    }

    @Test func measuresPointsInMetres() {
        #expect(close(WebMercator.metresPerPoint(lat: 0, zoom: 0), 156_543.034, 0.01))
        #expect(close(WebMercator.metresPerPoint(lat: 60, zoom: 1), 156_543.034 / 4, 0.01))
    }

    @Test func wrapsAcrossTheAntimeridian() {
        #expect(close(WebMercator.wrappedDeltaX(from: 0.99, to: 0.01), 0.02))
        #expect(close(WebMercator.wrappedDeltaX(from: 0.01, to: 0.99), -0.02))
        #expect(close(WebMercator.wrappedDeltaX(from: 0.2, to: 0.4), 0.2))
    }
}

@Suite struct WatchMapCameraTests {
    let camera = MapCamera(center: grandCentral, zoom: 15.3)

    @Test func centreIsTheMiddleOfTheScreen() {
        #expect(close(camera.point(for: grandCentral, in: watch), CGPoint(x: 104, y: 124), 1e-6))
    }

    @Test func screenPointsRoundTrip() {
        let point = CGPoint(x: 31, y: 200)
        #expect(close(camera.point(for: camera.coordinates(at: point, in: watch), in: watch), point, 1e-6))
    }

    @Test func panningMovesTheContentWithTheFinger() {
        let before = camera.point(for: grandCentral, in: watch)
        let moved = camera.panned(by: CGVector(dx: 40, dy: -25))
        #expect(close(moved.point(for: grandCentral, in: watch), CGPoint(x: before.x + 40, y: before.y - 25), 1e-6))
    }

    @Test func zoomingKeepsTheAnchorStill() {
        let anchor = CGPoint(x: 50, y: 70)
        let place = camera.coordinates(at: anchor, in: watch)
        let zoomed = camera.zoomed(to: 16.8, about: anchor, in: watch)
        #expect(close(zoomed.zoom, 16.8))
        #expect(close(zoomed.point(for: place, in: watch), anchor, 1e-6))
    }

    @Test func clampsTheZoomRange() {
        #expect(MapCamera(center: grandCentral, zoom: 25).zoom == 18)
        #expect(MapCamera(center: grandCentral, zoom: 0).zoom == 2)
    }

    @Test func fitsARouteInsideThePadding() throws {
        let route = [grandCentral, Coordinates(lat: 40.7484, lng: -73.9857)]
        let fitted = try #require(MapCamera.fitting(route, in: watch, padding: 24, maxZoom: 16))
        for point in route.map({ fitted.point(for: $0, in: watch) }) {
            #expect(point.x >= 23.99 && point.x <= watch.width - 23.99 && point.y >= 23.99 && point.y <= watch.height - 23.99)
        }
        #expect(MapCamera.fitting([grandCentral], in: watch, padding: 24, maxZoom: 16)?.zoom == 16)
        #expect(MapCamera.fitting([], in: watch, padding: 24, maxZoom: 16) == nil)
    }
}

@Suite struct WatchTilePyramidTests {
    let pyramid = TilePyramid()

    @Test func levelIsTheRoundedZoom() {
        #expect(pyramid.level(for: 15.49) == 15)
        #expect(pyramid.level(for: 15.5) == 16)
        #expect(TilePyramid(minZoom: 0, maxZoom: 14).level(for: 17) == 14)
    }

    /// Every point of the screen lies in some tile, at any fractional zoom.
    @Test(arguments: [2.0, 12.3, 15.0, 15.49, 15.5, 15.71, 17.99])
    func coversTheViewport(zoom: Double) {
        let camera = MapCamera(center: grandCentral, zoom: zoom)
        let level = pyramid.level(for: zoom)
        let slots = pyramid.cover(camera, viewport: watch, level: level)
        let size = 256 * pow(2, zoom - Double(level))
        #expect(slots.allSatisfy { close($0.rect.width, size, 1e-6) && $0.id.z == level })
        #expect(size >= 256 / 1.4143 && size <= 256 * 1.4143)
        for x in stride(from: 0.5, to: watch.width, by: 7) {
            for y in stride(from: 0.5, to: watch.height, by: 7) {
                #expect(slots.contains { $0.rect.contains(CGPoint(x: x, y: y)) })
            }
        }
        #expect(slots.count == Set(slots.map(\.id)).count || zoom < 3)
    }

    @Test func nearestTheCentreComesFirst() throws {
        let camera = MapCamera(center: grandCentral, zoom: 15.7)
        let first = try #require(pyramid.cover(camera, viewport: watch, level: 16).first)
        #expect(first.rect.contains(CGPoint(x: watch.width / 2, y: watch.height / 2)))
        #expect(first.id == TileID(z: 16, x: Int(WebMercator.unit(grandCentral).x * 65536), y: Int(WebMercator.unit(grandCentral).y * 65536)))
    }

    @Test func wrapsTileColumnsAtTheAntimeridian() {
        let camera = MapCamera(center: Coordinates(lat: 0, lng: 179.99), zoom: 4)
        let xs = Set(pyramid.cover(camera, viewport: watch, level: 4).map(\.id.x))
        #expect(xs.contains(15) && xs.contains(0))
        #expect(xs.allSatisfy { (0..<16).contains($0) })
    }

    @Test func dropsRowsBeyondThePoles() {
        let camera = MapCamera(center: Coordinates(lat: 85, lng: 0), zoom: 3)
        #expect(pyramid.cover(camera, viewport: watch, level: 3).allSatisfy { $0.id.y >= 0 && $0.id.y < 8 })
    }

    @Test func drawsATileThatIsThere() {
        let slot = TileSlot(id: TileID(z: 15, x: 10, y: 20), rect: CGRect(x: 10, y: 20, width: 300, height: 300))
        #expect(pyramid.draws(for: [slot], isAvailable: { $0 == slot.id }) == [TileDraw(tile: slot.id, rect: slot.rect, clip: slot.rect)])
    }

    @Test func scalesTheParentWhileTheTileLoads() {
        let tile = TileID(z: 15, x: 11, y: 20)
        let slot = TileSlot(id: tile, rect: CGRect(x: 100, y: 50, width: 200, height: 200))
        let draws = pyramid.draws(for: [slot], isAvailable: { $0 == TileID(z: 14, x: 5, y: 10) })
        #expect(draws == [TileDraw(tile: TileID(z: 14, x: 5, y: 10), rect: CGRect(x: -100, y: 50, width: 400, height: 400), clip: slot.rect)])
    }

    @Test func climbsUpToFourLevels() {
        let tile = TileID(z: 15, x: 37, y: 21)
        let slot = TileSlot(id: tile, rect: CGRect(x: 0, y: 0, width: 100, height: 100))
        let grand = TileID(z: 11, x: 37 >> 4, y: 21 >> 4)
        let draws = pyramid.draws(for: [slot], isAvailable: { $0 == grand })
        #expect(draws.count == 1)
        #expect(draws[0].rect == CGRect(x: -500, y: -500, width: 1600, height: 1600))
        #expect(pyramid.draws(for: [slot], isAvailable: { $0 == TileID(z: 10, x: 37 >> 5, y: 21 >> 5) }).isEmpty)
    }

    @Test func prefersTheNearestAncestor() {
        let slot = TileSlot(id: TileID(z: 15, x: 8, y: 8), rect: CGRect(x: 0, y: 0, width: 256, height: 256))
        let draws = pyramid.draws(for: [slot], isAvailable: { $0.z == 13 || $0.z == 14 })
        #expect(draws.map(\.tile) == [TileID(z: 14, x: 4, y: 4)])
    }

    @Test func fillsFromChildrenWhenZoomingOut() {
        let slot = TileSlot(id: TileID(z: 14, x: 4, y: 4), rect: CGRect(x: 0, y: 0, width: 200, height: 200))
        let children: Set = [TileID(z: 15, x: 8, y: 8), TileID(z: 15, x: 9, y: 9)]
        let draws = pyramid.draws(for: [slot], isAvailable: children.contains)
        #expect(draws == [
            TileDraw(tile: TileID(z: 15, x: 8, y: 8), rect: CGRect(x: 0, y: 0, width: 100, height: 100), clip: CGRect(x: 0, y: 0, width: 100, height: 100)),
            TileDraw(tile: TileID(z: 15, x: 9, y: 9), rect: CGRect(x: 100, y: 100, width: 100, height: 100), clip: CGRect(x: 100, y: 100, width: 100, height: 100)),
        ])
    }

    @Test func drawsChildrenOverTheParent() {
        let slot = TileSlot(id: TileID(z: 14, x: 4, y: 4), rect: CGRect(x: 0, y: 0, width: 200, height: 200))
        let draws = pyramid.draws(for: [slot], isAvailable: { $0 == TileID(z: 13, x: 2, y: 2) || $0 == TileID(z: 15, x: 9, y: 8) })
        #expect(draws.map(\.tile) == [TileID(z: 13, x: 2, y: 2), TileID(z: 15, x: 9, y: 8)])
    }

    @Test func leavesTheBackgroundWithNothingInMemory() {
        let slot = TileSlot(id: TileID(z: 14, x: 4, y: 4), rect: CGRect(x: 0, y: 0, width: 200, height: 200))
        #expect(pyramid.draws(for: [slot], isAvailable: { _ in false }).isEmpty)
    }

    @Test func fetchesVisibleThenParentThenTheRingOnceStill() {
        let camera = MapCamera(center: grandCentral, zoom: 15.2)
        let visible = pyramid.cover(camera, viewport: watch, level: 15).map(\.id)
        let parents = Set(pyramid.cover(camera, viewport: watch, level: 14).map(\.id))
        let moving = pyramid.fetchOrder(camera, viewport: watch, still: false)
        #expect(Array(moving.prefix(visible.count)) == visible)
        #expect(Set(moving.dropFirst(visible.count)) == parents)
        let still = pyramid.fetchOrder(camera, viewport: watch, still: true)
        #expect(Array(still.prefix(moving.count)) == moving)
        #expect(still.count > moving.count)
        #expect(still.dropFirst(moving.count).allSatisfy { $0.z == 15 && !visible.contains($0) })
    }

    @Test func retainsTheViewTheRingAndTheParents() {
        let camera = MapCamera(center: grandCentral, zoom: 15.2)
        let kept = pyramid.retained(camera, viewport: watch)
        #expect(Set(pyramid.fetchOrder(camera, viewport: watch, still: true)).isSubset(of: kept))
        let far = camera.panned(by: CGVector(dx: 2000, dy: 0))
        #expect(pyramid.retained(far, viewport: watch).isDisjoint(with: pyramid.cover(camera, viewport: watch, level: 15).map(\.id)))
    }
}

@Suite struct WatchTileFetchQueueTests {
    let tiles = (0..<8).map { TileID(z: 15, x: $0, y: 0) }
    let now = Date(timeIntervalSince1970: 1_000_000)

    @Test func startsAtMostFourInPriorityOrder() {
        var queue = TileFetchQueue()
        let started = queue.start(wanted: tiles, isLoaded: { $0 == tiles[1] }, now: now)
        #expect(started == [tiles[0], tiles[2], tiles[3], tiles[4]])
        #expect(queue.start(wanted: tiles, isLoaded: { _ in false }, now: now).isEmpty)
        queue.succeeded(tiles[0])
        #expect(queue.start(wanted: tiles, isLoaded: { $0 == tiles[0] || $0 == tiles[1] }, now: now) == [tiles[5]])
    }

    @Test func retriesOnceAfterTwoSecondsThenWaitsForAMove() {
        var queue = TileFetchQueue()
        _ = queue.start(wanted: [tiles[0]], isLoaded: { _ in false }, now: now)
        queue.failed(tiles[0], now: now)
        #expect(queue.start(wanted: [tiles[0]], isLoaded: { _ in false }, now: now.addingTimeInterval(1.9)).isEmpty)
        #expect(queue.nextRetry(after: now) == now.addingTimeInterval(2))
        #expect(queue.start(wanted: [tiles[0]], isLoaded: { _ in false }, now: now.addingTimeInterval(2)) == [tiles[0]])
        queue.failed(tiles[0], now: now.addingTimeInterval(3))
        #expect(queue.start(wanted: [tiles[0]], isLoaded: { _ in false }, now: now.addingTimeInterval(60)).isEmpty)
        queue.mapMoved(now: now.addingTimeInterval(61))
        #expect(queue.start(wanted: [tiles[0]], isLoaded: { _ in false }, now: now.addingTimeInterval(61)) == [tiles[0]])
    }

    @Test func honoursRetryAfterEvenWhenTheMapMoves() {
        var queue = TileFetchQueue()
        _ = queue.start(wanted: [tiles[0]], isLoaded: { _ in false }, now: now)
        queue.failed(tiles[0], now: now, retryAfter: 30)
        queue.mapMoved(now: now.addingTimeInterval(1))
        #expect(queue.start(wanted: [tiles[0]], isLoaded: { _ in false }, now: now.addingTimeInterval(29)).isEmpty)
        #expect(queue.start(wanted: [tiles[0]], isLoaded: { _ in false }, now: now.addingTimeInterval(30)) == [tiles[0]])
    }

    @Test func cancelsRequestsTheCameraNoLongerKeeps() {
        var queue = TileFetchQueue()
        _ = queue.start(wanted: tiles, isLoaded: { _ in false }, now: now)
        #expect(Set(queue.prune(keeping: [tiles[1], tiles[2]])) == [tiles[0], tiles[3]])
        #expect(queue.inFlight == [tiles[1], tiles[2]])
    }
}

@Suite struct WatchMapMotionTests {
    @Test func coastsAndComesToRest() {
        let inertia = MapInertia(velocity: CGVector(dx: 1200, dy: -500))
        let speed = hypot(1200.0, 500.0)
        #expect(close(inertia.duration, log(MapInertia.restSpeed / speed) / (log(0.998) * 1000), 1e-9))
        let end = inertia.offset(after: inertia.duration)
        let total = 1 / -(log(0.998) * 1000)
        #expect(close(hypot(end.dx, end.dy), speed * total - MapInertia.restSpeed * total, 1e-6))
        #expect(inertia.offset(after: inertia.duration + 5) == end)
        #expect(inertia.offset(after: 0) == CGVector(dx: 0, dy: 0))
    }

    @Test func decaysAtTheScrollViewRate() {
        let inertia = MapInertia(velocity: CGVector(dx: 1000, dy: 0))
        let a = inertia.offset(after: 0.1).dx, b = inertia.offset(after: 0.101).dx
        #expect(close((b - a) / 0.001, 1000 * pow(0.998, 100), 1))
        #expect(close(inertia.offset(after: 0.001).dx, 1, 0.01))
    }

    @Test func aSlowReleaseDoesNotCoast() {
        #expect(MapInertia(velocity: CGVector(dx: 10, dy: 5)).duration == 0)
    }

    @Test func coastAnimationPansTheCamera() {
        let start = Date(timeIntervalSince1970: 0)
        let camera = MapCamera(center: grandCentral, zoom: 15)
        let inertia = MapInertia(velocity: CGVector(dx: 800, dy: 0))
        let animation = MapAnimation(from: camera, kind: .coast(inertia), start: start, viewport: watch)
        let at = start.addingTimeInterval(0.3)
        let expected = camera.panned(by: inertia.offset(after: 0.3))
        #expect(close(animation.camera(at: at).point(for: grandCentral, in: watch), expected.point(for: grandCentral, in: watch), 1e-3))
        #expect(!animation.isFinished(at: at))
        #expect(animation.isFinished(at: start.addingTimeInterval(inertia.duration + 1e-6)))
    }

    @Test func doubleTapZoomKeepsTheTappedPlaceStill() {
        let start = Date(timeIntervalSince1970: 0)
        let camera = MapCamera(center: grandCentral, zoom: 14.4)
        let tap = CGPoint(x: 60, y: 180)
        let place = camera.coordinates(at: tap, in: watch)
        let animation = MapAnimation(from: camera, kind: .zoom(to: 15, anchor: tap), start: start, viewport: watch)
        for t in [0.0, 0.1, 0.25] {
            #expect(close(animation.camera(at: start.addingTimeInterval(t)).point(for: place, in: watch), tap, 1e-6))
        }
        #expect(close(animation.camera(at: start.addingTimeInterval(0.25)).zoom, 15))
        #expect(close(animation.camera(at: start.addingTimeInterval(0.1)).zoom, 14.4 + 0.6 * MapAnimation.easeOut(0.4)))
    }

    @Test func moveEndsOnTheTarget() {
        let start = Date(timeIntervalSince1970: 0)
        let target = MapCamera(center: Coordinates(lat: 40.70, lng: -74.01), zoom: 16)
        let animation = MapAnimation(from: MapCamera(center: grandCentral, zoom: 11), kind: .move(to: target), start: start, viewport: watch)
        let end = animation.camera(at: start.addingTimeInterval(1))
        #expect(close(end.center.lat, target.center.lat, 1e-9) && close(end.center.lng, target.center.lng, 1e-9) && end.zoom == 16)
    }
}

@Suite struct WatchCrownZoomTests {
    @Test func mapsTheCrownToTheZoomRange() {
        let crown = CrownZoom()
        #expect(crown.zoom(for: 12.5) == 12.5)
        #expect(crown.zoom(for: 40) == 18)
        #expect(crown.zoom(for: -3) == 2)
        #expect(crown.crownRange == 2...18)
    }

    @Test func scalesLevelsPerUnitBothWays() {
        let crown = CrownZoom(levelsPerUnit: 3)
        #expect(crown.crownRange == (2.0 / 3)...6)
        #expect(close(crown.zoom(for: 5), 15))
        for zoom in [2.0, 7.25, 13.9, 18] { #expect(close(crown.zoom(for: crown.crown(for: zoom)), zoom)) }
        #expect(close(crown.crown(for: 30), 6))
    }

    @Test func stepsLandOnWholeLevels() {
        let crown = CrownZoom()
        #expect(crown.zoomIn(from: 14.3) == 15)
        #expect(crown.zoomIn(from: 15) == 16)
        #expect(crown.zoomIn(from: 17.6) == 18)
        #expect(crown.zoomOut(from: 14.3) == 14)
        #expect(crown.zoomOut(from: 2.4) == 2)
    }

    @Test func namesTheScale() {
        #expect(MapZoomScale(zoom: 16) == .street)
        #expect(MapZoomScale(zoom: 13) == .neighbourhood)
        #expect(MapZoomScale(zoom: 10) == .city)
        #expect(MapZoomScale(zoom: 5) == .region)
    }
}

@Suite struct WatchTileCacheTests {
    @Test func evictsTheLeastRecentlyUsed() {
        var cache = LRUCache<Int, String>(capacity: 3)
        cache.insert("a", for: 1)
        cache.insert("b", for: 2)
        cache.insert("c", for: 3)
        _ = cache.value(for: 1)
        #expect(cache.insert("d", for: 4) == [2])
        #expect(cache.keysByAge == [3, 1, 4])
    }

    @Test func boundsByCost() {
        var cache = LRUCache<String, Int>(capacity: 100)
        cache.insert(0, for: "a", cost: 60)
        cache.insert(0, for: "b", cost: 30)
        #expect(cache.insert(0, for: "c", cost: 50) == ["a"])
        #expect(cache.totalCost == 80)
        cache.insert(0, for: "b", cost: 10)
        #expect(cache.totalCost == 60)
    }

    @Test func diskCacheShowsAnOlderVersionAndEvictsByBytes() async throws {
        let directory = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer { try? FileManager.default.removeItem(at: directory) }
        let disk = TileDiskCache(directory: directory, capacity: 10)
        await disk.write(Data(repeating: 1, count: 6), slot: "watch-dark/2/15/1/1", version: "v1")
        let old = try #require(await disk.read(slot: "watch-dark/2/15/1/1", version: "v2"))
        #expect(!old.isCurrent && old.data.count == 6)
        await disk.write(Data(repeating: 2, count: 6), slot: "watch-dark/2/15/1/2", version: "v2")
        #expect(await disk.read(slot: "watch-dark/2/15/1/1", version: "v2") == nil)
        #expect(await disk.read(slot: "watch-dark/2/15/1/2", version: "v2")?.isCurrent == true)
        let reopened = TileDiskCache(directory: directory, capacity: 10)
        #expect(await reopened.read(slot: "watch-dark/2/15/1/2", version: "v2")?.data.count == 6)
    }
}

@Suite struct WatchRasterTileManifestTests {
    let manifest = RasterTileManifest(version: "abc", variants: ["watch-light", "watch-dark"], template: "/tiles/raster/{version}/{variant}/{scale}/{z}/{x}/{y}.webp",
                                      attribution: "© OpenStreetMap contributors")

    @Test func resolvesTheTemplateAgainstTheAPI() {
        let base = URL(string: "https://api.parchment.app/tiles/raster/manifest")!
        #expect(manifest.url(for: TileID(z: 15, x: 9650, y: 12314), variant: "watch-dark", scale: 2, base: base)?.absoluteString
            == "https://api.parchment.app/tiles/raster/abc/watch-dark/2/15/9650/12314.webp")
        var local = manifest
        local.template = "http://localhost:8731/tiles/{version}/{variant}/{scale}/{z}/{x}/{y}.png"
        #expect(local.url(for: TileID(z: 1, x: 0, y: 1), variant: "watch-dark", scale: 1, base: base)?.absoluteString
            == "http://localhost:8731/tiles/abc/watch-dark/1/1/0/1.png")
    }

    @Test func picksTheDarkVariantAndTheScreenScale() {
        #expect(manifest.preferredVariant == "watch-dark")
        var topo = manifest
        topo.variants = ["outdoors-dark", "outdoors-dark-ft", "watch-light", "watch-dark"]
        #expect(topo.preferredVariant == "watch-dark")
        #expect(manifest.scale(for: 2) == 2)
        #expect(manifest.scale(for: 1) == 1)
        #expect(manifest.scale(for: 3) == 2)
    }
}

@Suite struct WatchRoutePathTests {
    @Test func thinsStraightRunsAndKeepsCorners() {
        let line = (0...10).map { Coordinates(lat: 40.75, lng: -73.99 + Double($0) * 0.001) }
        let corner = line + (1...10).map { Coordinates(lat: 40.75 + Double($0) * 0.001, lng: -73.98) }
        let thinned = RouteThinning.thin(corner)
        let expected = [corner.first!, Coordinates(lat: 40.75, lng: -73.98), corner.last!]
        #expect(thinned.count == 3)
        #expect(zip(thinned, expected).allSatisfy { close($0.lat, $1.lat, 1e-9) && close($0.lng, $1.lng, 1e-9) })
    }

    @Test func joinsEveryLegsGeometry() throws {
        let json = """
        { "trips": [ { "trip": { "earliestStartTime": "2026-12-11T09:00:00Z", "latestEndTime": "2026-12-11T09:20:00Z", "segments": [
            { "mode": "walking", "geometry": [ { "lat": 40.75, "lng": -73.99, "elevation": 10 }, { "lat": 40.751, "lng": -73.99 } ] },
            { "mode": "multimodal", "details": { "multimodalSegments": [
                { "mode": "transit", "geometry": [ { "lat": 40.751, "lng": -73.99 }, { "lat": 40.76, "lng": -73.98 } ] } ] } }
        ] } } ] }
        """
        let response = try JSONDecoder().decode(LeavePlan.Response.self, from: Data(json.utf8))
        let path = WatchRouteService.path(try #require(response.trips.first).trip)
        #expect(path.first == Coordinates(lat: 40.75, lng: -73.99))
        #expect(path.last == Coordinates(lat: 40.76, lng: -73.98))
        #expect(path.count == 3)
    }
}
