import type { TripsResponse } from '@/types/directions.types'
import type { EmbedRect, EmbedTripFrame } from './protocol'

/**
 * The part of a `w`×`h` frame to compose in — a rect the host named, or the
 * largest strip its panel leaves, as the app's visible map area is — less a
 * little breathing room, and which way it runs: a band across the top or
 * bottom (`wide`), or a strip down one side.
 */
export function freeFrameArea(
  w: number,
  h: number,
  named: EmbedRect | null | undefined,
  r: EmbedRect | null,
) {
  let free = { x: 0, y: 0, width: w, height: h }
  if (named) free = named
  else if (r) {
    free = [
      { x: 0, y: 0, width: Math.max(0, r.x), height: h },
      {
        x: r.x + r.width,
        y: 0,
        width: Math.max(0, w - (r.x + r.width)),
        height: h,
      },
      { x: 0, y: 0, width: w, height: Math.max(0, r.y) },
      {
        x: 0,
        y: r.y + r.height,
        width: w,
        height: Math.max(0, h - (r.y + r.height)),
      },
    ].sort((a, b) => b.width * b.height - a.width * a.height)[0]!
    // A panel covering nearly everything leaves nothing to frame in: use it all.
    if (free.width * free.height < w * h * 0.08)
      free = { x: 0, y: 0, width: w, height: h }
  }
  const mx = Math.min(48, free.width * 0.1) + 8
  const my = Math.min(32, free.height * 0.12) + 6
  return {
    w,
    h,
    box: {
      x: free.x + mx,
      y: free.y + my,
      width: Math.max(24, free.width - 2 * mx),
      height: Math.max(24, free.height - 2 * my),
    },
    wide: free.width >= free.height,
  }
}

/** Compass bearing from `a` to `b`, in degrees. */
export function bearingBetween(
  a: { lng: number; lat: number },
  b: { lng: number; lat: number },
) {
  const k = Math.cos((((a.lat + b.lat) / 2) * Math.PI) / 180)
  return (Math.atan2((b.lng - a.lng) * k, b.lat - a.lat) * 180) / Math.PI
}

/** The points to frame: the shown trips whole, or the way to the first stop and a little of the ride. */
export function tripFramePoints(
  ids: string[],
  frame: EmbedTripFrame,
  from: TripsResponse | null,
): { lng: number; lat: number }[] {
  const trips = (from?.trips ?? []).filter(t => ids.includes(t.id))
  const pts: { lng: number; lat: number }[] = []
  for (const trip of trips) {
    for (const seg of trip.segments) {
      const line = (seg.geometry ?? []) as { lng: number; lat: number }[]
      if (frame === 'first-leg' && seg.mode === 'transit') {
        // The platform and the first stretch of the line out of it.
        pts.push(...line.slice(0, Math.max(2, Math.ceil(line.length * 0.25))))
        return pts
      }
      pts.push(...line)
    }
  }
  return pts
}
