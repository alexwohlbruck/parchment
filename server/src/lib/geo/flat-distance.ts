const METERS_PER_DEGREE = 111_320

type Point = { lat: number; lng: number }

// Equirectangular: cheap and accurate over a few kilometres.
export function flatMeters(a: Point, b: Point): number {
  const cos = Math.cos(((a.lat + b.lat) / 2) * (Math.PI / 180))
  return Math.hypot((b.lng - a.lng) * cos, b.lat - a.lat) * METERS_PER_DEGREE
}

export function boundsAround(center: Point, radiusMeters: number) {
  const dLat = radiusMeters / METERS_PER_DEGREE
  const dLng = radiusMeters / (METERS_PER_DEGREE * Math.cos((center.lat * Math.PI) / 180))
  return {
    north: center.lat + dLat,
    south: center.lat - dLat,
    east: center.lng + dLng,
    west: center.lng - dLng,
  }
}
