import { tripPlaceStops, type TripPlaceStop } from '@/lib/directions/trip-stops'

export interface WaypointEntry<W> {
  kind: 'waypoint'
  wp: W
  waypointIndex: number
  /** The segment this stop follows; -1 for the start. */
  after: number
}

export interface SegmentEntry {
  kind: 'segment'
  // eslint-disable-next-line @typescript-eslint/no-explicit-any
  segment: any
  segmentIndex: number
}

export interface PlaceStopEntry extends TripPlaceStop {
  kind: 'place-stop'
}

/** Walking up to your own car or bike, where the next leg starts. */
export interface PickupEntry {
  kind: 'pickup'
  segmentIndex: number
  mode: string
  vehicle: string
  label: string | null
  time: string | null
}

export type TimelineEntry<W> = WaypointEntry<W> | SegmentEntry | PlaceStopEntry | PickupEntry

// eslint-disable-next-line @typescript-eslint/no-explicit-any
export function pickupBefore(segments: any[], index: number): PickupEntry | null {
  const segment = segments[index]
  const vehicle = segment.ownership === 'personal' && segment.mode !== 'walking' && segment.mode !== 'transit' ? segment.vehicle?.name : null
  if (!vehicle || segments[index - 1]?.mode !== 'walking') return null
  const label = segment.start?.label && segment.start.label !== vehicle ? segment.start.label : null
  return { kind: 'pickup', segmentIndex: index, mode: segment.mode, vehicle, label, time: segment.startTime ? String(segment.startTime) : null }
}

/**
 * A trip as the rows of its timeline: the stops the traveller asked for, the
 * legs between them, and the pickups and places the plan added. `fallback`
 * supplies an end the request did not name.
 */
export function tripTimelineEntries<W extends { role: string }>(
  // eslint-disable-next-line @typescript-eslint/no-explicit-any
  segs: any[],
  wps: W[],
  fallback: { origin: () => W; destination: () => W; stopLabel: string },
): TimelineEntry<W>[] {
  const placeStops = new Map(tripPlaceStops(segs, fallback.stopLabel).map(s => [s.segmentIndex, s]))

  const origin = wps.find(w => w.role === 'origin')
  const list: TimelineEntry<W>[] = [{
    kind: 'waypoint',
    waypointIndex: 0,
    after: -1,
    wp: origin ?? fallback.origin(),
  }]

  for (let i = 0; i < segs.length; i++) {
    const pickup = pickupBefore(segs, i)
    if (pickup) list.push(pickup)
    list.push({ kind: 'segment', segment: segs[i], segmentIndex: i })

    const stop = placeStops.get(i)
    if (stop) list.push({ kind: 'place-stop', ...stop })

    // A stop sits at the end of its leg, not after every segment.
    const nextSeg = segs[i + 1]
    const viaIndex = nextSeg ? nextSeg.legIndex ?? 0 : null
    if (viaIndex !== null && viaIndex !== (segs[i].legIndex ?? 0) && viaIndex < wps.length - 1) {
      const via = wps[viaIndex]
      if (via?.role === 'via') list.push({ kind: 'waypoint', wp: via, waypointIndex: viaIndex, after: i })
    }
  }

  const dest = wps.find(w => w.role === 'destination')
  list.push({
    kind: 'waypoint',
    waypointIndex: Math.max(wps.length - 1, 1),
    after: segs.length - 1,
    wp: dest ?? fallback.destination(),
  })
  return list
}

/** The segment a row belongs to: its own, or the one a stop follows. */
export function segmentAfter(entry: TimelineEntry<unknown>): number {
  if (entry.kind === 'waypoint') return entry.after
  return entry.segmentIndex
}

/** Whether a row is behind a traveller on segment `current`. */
export function isPastEntry(
  entry: TimelineEntry<unknown>,
  current: number | null | undefined,
  segmentCount: number,
): boolean {
  if (current == null) return false
  const at = segmentAfter(entry)
  if (entry.kind === 'pickup') return at <= current
  return entry.kind === 'segment' ? at < current : at < current && at < segmentCount - 1
}

// eslint-disable-next-line @typescript-eslint/no-explicit-any
export function verbOf(segment: any): 'walking' | 'cycling' | 'scooter' | 'driving' | null {
  if (segment.mode === 'walking') return 'walking'
  if (segment.mode === 'driving') return 'driving'
  if (segment.mode === 'cycling' || segment.mode === 'biking') {
    return segment.sharedMobilityDetails?.vehicleType === 'scooter' ? 'scooter' : 'cycling'
  }
  return null
}
