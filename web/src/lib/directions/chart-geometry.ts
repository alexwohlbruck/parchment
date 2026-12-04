/** A line and its per-vertex elevations as the points the elevation chart plots. */
export function chartGeometry(geometry: readonly (readonly [number, number])[], elevation?: readonly number[]) {
  return geometry.map(([lng, lat], i) => ({ lng, lat, elevation: elevation?.[i] }))
}
