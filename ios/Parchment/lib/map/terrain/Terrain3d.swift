/// The parts of the map engine 3D terrain needs.
protocol TerrainMap: AnyObject {
    func hasSource(_ id: String) -> Bool
    func addSource(_ id: String, _ source: TerrainControls.Source)
    func removeSource(_ id: String)
    func setTerrain(_ terrain: TerrainControls.Terrain?)
    var centerClampedToGround: Bool { get set }
}

/// Turns 3D terrain on or off, as the web's `setMap3dTerrain` does.
enum Terrain3d {
    static func apply(_ on: Bool, controls: TerrainControls, to map: TerrainMap) {
        let present = map.hasSource(controls.sourceId)
        if on {
            if !present { map.addSource(controls.sourceId, controls.source) }
            map.setTerrain(controls.terrain)
        } else if present {
            // A source the terrain still references can't be removed.
            map.setTerrain(nil)
            map.removeSource(controls.sourceId)
        }
        map.centerClampedToGround = on
    }
}
