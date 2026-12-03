import type { Map as MaplibreMap, MapLibreEvent } from 'maplibre-gl'

/** Passed as `eventData` by a camera that jumps every frame, so each jump isn't taken for a finished move. */
export const FOLLOW_FRAME = { followFrame: true } as const
/** While following, the view counts as settled at most this often. */
export const FOLLOW_SETTLE_MS = 1000

type Listener = () => void

export function isFollowFrame(event: MapLibreEvent | undefined): boolean {
  return !!(event as { followFrame?: boolean } | undefined)?.followFrame
}

/** With no follow frame for this long, the camera has stopped following. */
const FOLLOW_LAPSE_MS = 1500

interface Hub {
  listeners: Set<Listener>
  /** Work held back while the camera follows, run just before the next settle. */
  held: Set<Listener>
  last: number
  lastFollow: number
  timer: ReturnType<typeof setTimeout> | null
  lapse: ReturnType<typeof setTimeout> | null
  onMoveEnd: (event: MapLibreEvent) => void
}

const hubs = new WeakMap<MaplibreMap, Hub>()

function hubFor(map: MaplibreMap): Hub {
  let hub = hubs.get(map)
  if (hub) return hub
  const emit = () => {
    hub!.timer = null
    hub!.last = performance.now()
    const held = [...hub!.held]
    hub!.held.clear()
    for (const work of held) work()
    for (const listener of [...hub!.listeners]) listener()
  }
  hub = {
    listeners: new Set(),
    held: new Set(),
    last: -Infinity,
    lastFollow: -Infinity,
    timer: null,
    lapse: null,
    onMoveEnd: event => {
      if (!isFollowFrame(event)) {
        if (hub!.timer) clearTimeout(hub!.timer)
        return emit()
      }
      hub!.lastFollow = performance.now()
      if (hub!.lapse) clearTimeout(hub!.lapse)
      hub!.lapse = setTimeout(() => {
        hub!.lapse = null
        if (hub!.held.size) emit()
      }, FOLLOW_LAPSE_MS)
      const wait = hub!.last + FOLLOW_SETTLE_MS - performance.now()
      if (wait <= 0) emit()
      else hub!.timer ??= setTimeout(emit, wait)
    },
  }
  hubs.set(map, hub)
  map.on('moveend', hub.onMoveEnd)
  return hub
}

/**
 * `moveend` for work that refreshes what the view shows. A user's move lands at once; a camera following the
 * traveller, which ends a move every frame, lands at most once per {@link FOLLOW_SETTLE_MS}.
 */
export function onViewSettled(map: MaplibreMap, listener: Listener): () => void {
  const hub = hubFor(map)
  hub.listeners.add(listener)
  return () => {
    hub.listeners.delete(listener)
    if (hub.listeners.size) return
    if (hub.timer) clearTimeout(hub.timer)
    if (hub.lapse) clearTimeout(hub.lapse)
    map.off('moveend', hub.onMoveEnd)
    hubs.delete(map)
  }
}

/** Whether a camera is following the traveller, jumping the view every frame. */
export function isFollowing(map: MaplibreMap): boolean {
  const hub = hubs.get(map)
  return !!hub && performance.now() - hub.lastFollow < FOLLOW_LAPSE_MS
}

/**
 * Wraps work that tile arrivals ask for. Tiles stream in all through a followed trip, so while the camera
 * follows the work is held and run once with the next settle; otherwise it runs straight away. Needs an
 * {@link onViewSettled} listener on the same map to deliver it.
 */
export function followPaced(map: MaplibreMap, work: Listener): Listener {
  return () => {
    const hub = hubs.get(map)
    if (hub && isFollowing(map)) hub.held.add(work)
    else work()
  }
}
