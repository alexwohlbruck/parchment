// The plan view: looking straight down, the map flattens to an orthographic drawing.
// MapLibre has no orthographic camera, so a very narrow field of view stands in for one.

/** How close to flat still counts as top-down: below any pitch a user can perceive. */
const TOP_DOWN_EPSILON = 0.001

/** Narrow enough to be indistinguishable from a true orthographic camera. */
export const ORTHO_FOV = 0.5

/** The plan view's clip planes, as multiples of the camera's distance to the map: a thin slab around the map plane. */
const ORTHO_NEAR = 0.5
const ORTHO_FAR = 2

/** The zoom at which MapLibre's globe has finished easing into a flat Mercator map. */
const GLOBE_FLATTENS_AT = 12
/** Below this the sphere's edge can be on screen and it reads as a disc. */
const SPHERE_READS_AS_OBJECT = 6

/** Degrees of pitch over which the plan-view roof outline fades out. */
const ROOF_EDGE_FADE_PITCH = 8

/** Whether the globe render path is in use: derived from zoom, which is right before the frame that the transform's own flag lags. */
export function globeRendersAt(globeProjection: boolean, zoom: number): boolean {
  return globeProjection && zoom < GLOBE_FLATTENS_AT
}

export function sphereVisibleAt(globeProjection: boolean, zoom: number): boolean {
  return globeProjection && zoom < SPHERE_READS_AS_OBJECT
}

/** Flat on, on a flat map. Any pitch gets the perspective camera back; so does the globe. */
export function isTopDown(pitch: number, globeRendering: boolean): boolean {
  return !globeRendering && Math.abs(pitch) < TOP_DOWN_EPSILON
}

/** Near and far planes for the plan view, closed in around the map from where the narrow field of view puts the camera. */
export function planClipPlanes(fovDegrees: number, viewHeight: number): { nearZ: number; farZ: number } {
  const fov = (fovDegrees * Math.PI) / 180
  const distance = viewHeight / 2 / Math.tan(fov / 2)
  return { nearZ: distance * ORTHO_NEAR, farZ: distance * ORTHO_FAR }
}

/** The building footprint outline's opacity: full when flat on, gone by a few degrees of pitch. To two decimals. */
export function roofEdgeOpacity(pitch: number): number {
  return Math.round((1 - Math.min(Math.abs(pitch) / ROOF_EDGE_FADE_PITCH, 1)) * 100) / 100
}
