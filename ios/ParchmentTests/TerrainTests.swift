import Foundation
@testable import Parchment
@testable import ParchmentKit
import Testing

private let controlsJSON = #"""
{
  "buildings3d": { "layer": "Building 3D", "on": {}, "off": {} },
  "terrain3d": {
    "sourceId": "terrain-dem",
    "source": {
      "type": "raster-dem",
      "tiles": ["https://tiles.mapterhorn.com/{z}/{x}/{y}.webp"],
      "encoding": "terrarium",
      "tileSize": 512,
      "maxzoom": 15,
      "attribution": "© Mapterhorn"
    },
    "terrain": { "source": "terrain-dem", "exaggeration": 1, "shading": 2.5 }
  }
}
"""#

private func controls() throws -> TerrainControls {
    try TerrainControls.parse(controls: Data(controlsJSON.utf8))
}

private final class FakeTerrainMap: TerrainMap {
    var sources: Set<String> = []
    var terrain: TerrainControls.Terrain?
    var centerClampedToGround = false
    var calls: [String] = []

    func hasSource(_ id: String) -> Bool { sources.contains(id) }
    func addSource(_ id: String, _ source: TerrainControls.Source) {
        sources.insert(id)
        calls.append("add \(id)")
    }
    func removeSource(_ id: String) {
        #expect(terrain?.source != id, "removed a source the terrain still uses")
        sources.remove(id)
        calls.append("remove \(id)")
    }
    func setTerrain(_ terrain: TerrainControls.Terrain?) {
        self.terrain = terrain
        calls.append(terrain == nil ? "clear terrain" : "set terrain")
    }
}

struct TerrainControlsTests {
    @Test func readsTerrain3dFromControls() throws {
        let terrain = try controls()
        #expect(terrain.sourceId == "terrain-dem")
        #expect(terrain.source == .init(
            tiles: ["https://tiles.mapterhorn.com/{z}/{x}/{y}.webp"],
            encoding: "terrarium", tileSize: 512, maxzoom: 15, attribution: "© Mapterhorn"
        ))
        #expect(terrain.terrain == .init(source: "terrain-dem", exaggeration: 1, shading: 2.5))
    }

    @Test func defaultsToTrueHeightAndHonorsExplicitScales() throws {
        for (field, expected) in [("", 1.0), (#""exaggeration": 1.2,"#, 1.2), (#""exaggeration": 0,"#, 0.0)] {
            let json = controlsJSON.replacingOccurrences(of: #""exaggeration": 1,"#, with: field)
            let terrain = try TerrainControls.parse(controls: Data(json.utf8))
            let map = FakeTerrainMap()
            Terrain3d.apply(true, controls: terrain, to: map)
            #expect(map.terrain?.exaggeration == expected)
            #expect(map.terrain?.shading == 2.5)
        }
    }

    @Test func readsTheExportedControls() throws {
        let file = URL(filePath: #filePath).deletingLastPathComponent().appending(path: "../../web/public/styles/v1/manifest.json")
        guard let data = try? Data(contentsOf: file) else { return }
        let manifest = try StyleManifest.parse(data)
        let name = try #require(manifest.controlsFile)
        let exported = try TerrainControls.parse(controls: Data(contentsOf: file.deletingLastPathComponent().appending(path: name)))
        #expect(exported.terrain.source == exported.sourceId)
    }
}

struct Terrain3dTests {
    @Test func isOnByDefault() {
        #expect(MapSettingsStore(defaults: ephemeralDefaults()).terrain3d)
    }

    @Test func turningOnAddsTheSourceThenTheTerrain() throws {
        let map = FakeTerrainMap()
        Terrain3d.apply(true, controls: try controls(), to: map)
        #expect(map.calls == ["add terrain-dem", "set terrain"])
        #expect(map.terrain?.exaggeration == 1)
        #expect(map.terrain?.shading == 2.5)
        #expect(map.centerClampedToGround)
    }

    @Test func turningOnAgainKeepsTheSource() throws {
        let map = FakeTerrainMap()
        map.sources = ["terrain-dem"]
        Terrain3d.apply(true, controls: try controls(), to: map)
        #expect(map.calls == ["set terrain"])
    }

    @Test func turningOffClearsTheTerrainBeforeRemovingTheSource() throws {
        let map = FakeTerrainMap()
        let terrain = try controls()
        Terrain3d.apply(true, controls: terrain, to: map)
        map.calls = []
        Terrain3d.apply(false, controls: terrain, to: map)
        #expect(map.calls == ["clear terrain", "remove terrain-dem"])
        #expect(map.sources.isEmpty)
        #expect(!map.centerClampedToGround)
    }

    @Test func turningOffAFlatMapDoesNothing() throws {
        let map = FakeTerrainMap()
        Terrain3d.apply(false, controls: try controls(), to: map)
        #expect(map.calls.isEmpty)
    }
}
