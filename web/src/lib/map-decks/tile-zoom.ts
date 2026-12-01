/**
 * The zoom MapLibre loads a source's tiles at across a pitched view: the
 * centre's zoom near the camera, lower farther off (`defaultCalculateTileZoom`
 * in maplibre-gl, `createCalculateTileZoomFunction(9.314, 3)`). What a frame
 * shares is worked out here; the deck shader adds each point's own share from
 * its distance and angle to the camera, so a deck draws street detail only
 * where the road around it is loaded at street zoom.
 */
const HORIZON = (89.25 * Math.PI) / 180
const LEVELS_ON_SCREEN = 9.314
const COUNT_RATIO = 3

function integralOfCos(p: number, x1: number, x2: number) {
  const n = 10
  let sum = 0
  for (let i = 0; i < n; i++) sum += ((x2 - x1) / n) * Math.cos(x1 + ((i + 0.5) / n) * (x2 - x1)) ** p
  return sum
}

/**
 * [the zoom a point at the centre's distance and straight below the camera would get, the camera's distance to the
 * centre, how strongly the angle lowers it, the camera's height over the centre], distances in mercator units.
 */
export function tileZoomFrame(tr: { zoom: number; fovInRadians: number; pitchInRadians: number; cameraToCenterDistance: number; worldSize: number }): [number, number, number, number] {
  const fov = tr.fovInRadians
  const behaviour = 2 * ((LEVELS_ON_SCREEN - 1) / Math.log2(Math.cos(HORIZON - fov) / Math.cos(HORIZON)) - 1)
  const centre = tr.cameraToCenterDistance / tr.worldSize
  const flat = 2 * integralOfCos(behaviour - 1, 0, fov / 2)
  const highest = Math.min(HORIZON, tr.pitchInRadians + fov / 2)
  const lowest = Math.min(highest, tr.pitchInRadians - fov / 2)
  const count = integralOfCos(behaviour - 1, lowest, highest)
  const base = tr.zoom - Math.log2(Math.max(0.5, Math.cos(fov / 2))) - Math.log2(Math.max(1, count / flat / COUNT_RATIO)) / 2
  return [base, centre, behaviour, centre * Math.cos(tr.pitchInRadians)]
}

/** The tile zoom at a point `across` from the camera on the ground and `height` under it, as the deck shader works it. */
export function tileZoomAt([base, centre, behaviour]: [number, number, number, number], across: number, height: number): number {
  const distance = Math.hypot(across, height)
  return base + Math.log2(centre / distance) + (behaviour * Math.log2(height / distance)) / 2
}
