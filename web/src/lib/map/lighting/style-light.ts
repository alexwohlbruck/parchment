/**
 * The style's light as MapLibre lights buildings and the terrain with it:
 * cartesian in the map's frame (x east, y south, z up), turned with the
 * camera when it is anchored to the viewport.
 */
export function styleLight(map: any): { position: [number, number, number]; intensity: number } {
  const light = map?.style?.light
  const p = light?.properties?.get?.('position')
  let [x, y, z] = Array.isArray(p) ? p : p ? [p.x, p.y, p.z] : [0.5, -0.6, 0.62]
  if (light?.properties?.get?.('anchor') === 'viewport') {
    const th = ((map.getBearing?.() ?? 0) * Math.PI) / 180
    ;[x, y] = [x * Math.cos(th) - y * Math.sin(th), x * Math.sin(th) + y * Math.cos(th)]
  }
  return { position: [x, y, z], intensity: light?.properties?.get?.('intensity') ?? 0.5 }
}
