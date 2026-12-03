import {
  type RouteProfileType,
  getEdgeColor,
  getEdgeCaseColor,
} from '@/lib/directions/route-profile-colors'
import type { RouteEdgeSegment } from '@/types/directions.types'

/**
 * Build a Mapbox/MapLibre `interpolate` expression for line-gradient with
 * smooth transitions between color segments.
 *
 * For each segment we emit a "hold" stop (solid colour) and place two
 * closely-spaced stops at every boundary so the colours blend over a
 * short distance (~30 m or 1 % of the route, whichever is smaller).
 *
 * Returns: ['interpolate', ['linear'], ['line-progress'], f0, c0, f1, c1, …]
 * All fractions **strictly ascending**.
 */
export function routeGradientStops(
  edgeSegments: RouteEdgeSegment[],
  totalDist: number,
  profile: RouteProfileType,
  fallbackColor: string,
  useCase: boolean,
): any[] {
  if (totalDist === 0) {
    return ['interpolate', ['linear'], ['line-progress'], 0, fallbackColor, 1, fallbackColor]
  }

  // Half-width of the transition zone expressed as a fraction of the route.
  // ~10 m, capped at 0.4 % so short routes don't get entirely blurred.
  const TRANSITION_METERS = 10
  const halfT = Math.min(0.004, (TRANSITION_METERS / totalDist) / 2)

  // ---------- helpers ----------
  const colorFor = (edge: RouteEdgeSegment): string =>
    useCase
      ? getEdgeCaseColor(profile, edge, fallbackColor)
      : getEdgeColor(profile, edge, fallbackColor)

  // ---------- collect solid spans ----------
  // Each span: { start, end, color }   (fractions 0-1)
  interface Span { start: number; end: number; color: string }
  const spans: Span[] = []

  for (let i = 0; i < edgeSegments.length; i++) {
    const edge = edgeSegments[i]
    const s = Math.max(0, Math.min(1, edge.startDistance / totalDist))
    const e = Math.max(0, Math.min(1, edge.endDistance / totalDist))
    if (s >= e) continue

    const color = colorFor(edge)

    // Fill any gap before this edge with the fallback colour
    const prevEnd = spans.length > 0 ? spans[spans.length - 1].end : 0
    if (s > prevEnd + 1e-9) {
      spans.push({ start: prevEnd, end: s, color: fallbackColor })
    }

    spans.push({ start: s, end: e, color })
  }

  // Fill tail if last edge doesn't reach the end
  if (spans.length > 0 && spans[spans.length - 1].end < 1 - 1e-9) {
    spans.push({ start: spans[spans.length - 1].end, end: 1, color: fallbackColor })
  }
  // Fill everything if no edges matched
  if (spans.length === 0) {
    return ['interpolate', ['linear'], ['line-progress'], 0, fallbackColor, 1, fallbackColor]
  }

  // ---------- build interpolate stops ----------
  const raw: Array<{ frac: number; color: string }> = []

  for (let i = 0; i < spans.length; i++) {
    const span = spans[i]
    const prev = i > 0 ? spans[i - 1] : null

    if (!prev) {
      // First span — anchor at 0
      raw.push({ frac: 0, color: span.color })
    } else if (prev.color !== span.color) {
      // Transition zone between two different colours
      const boundary = span.start
      const tStart = Math.max(raw[raw.length - 1]?.frac ?? 0, boundary - halfT)
      const tEnd = Math.min(1, boundary + halfT)
      raw.push({ frac: tStart, color: prev.color })
      raw.push({ frac: tEnd, color: span.color })
    }
    // else same colour as previous span — no stop needed, colour carries over
  }

  // Anchor at 1
  const lastColor = spans[spans.length - 1].color
  if (raw.length === 0 || raw[raw.length - 1].frac < 1) {
    raw.push({ frac: 1, color: lastColor })
  }

  // ---------- deduplicate & enforce strictly ascending ----------
  const expr: any[] = ['interpolate', ['linear'], ['line-progress']]
  let lastFrac = -1

  for (const stop of raw) {
    // Nudge forward if we'd duplicate the previous fraction
    let frac = stop.frac
    if (frac <= lastFrac) frac = lastFrac + 1e-6
    frac = Math.min(1, frac)
    if (frac <= lastFrac) continue // can't fit

    expr.push(frac, stop.color)
    lastFrac = frac
  }

  // Safety: interpolate needs at least two stops
  if (expr.length < 5) {
    return ['interpolate', ['linear'], ['line-progress'], 0, fallbackColor, 1, fallbackColor]
  }

  return expr
}
