import type { Map as MaplibreMap, MapLibreEvent } from 'maplibre-gl'

/** Passed as `eventData` by a camera that jumps every frame, so each jump isn't taken for a finished move. */
export const FOLLOW_FRAME = { followFrame: true } as const
/** While following, the view counts as settled at most this often. */
export const FOLLOW_SETTLE_MS = 1000

type Listener = () => void

export function isFollowFrame(event: MapLibreEvent | undefined): boolean {
  return !!(event as { followFrame?: boolean } | undefined)?.followFrame
}

interface Hub {
  listeners: Set<Listener>
  last: number
  timer: ReturnType<typeof setTimeout> | null
  onMoveEnd: (event: MapLibreEvent) => void
}

const hubs = new WeakMap<MaplibreMap, Hub>()

function hubFor(map: MaplibreMap): Hub {
  let hub = hubs.get(map)
  if (hub) return hub
  const emit = () => {
    hub!.timer = null
    hub!.last = performance.now()
    for (const listener of [...hub!.listeners]) listener()
  }
  hub = {
    listeners: new Set(),
    last: -Infinity,
    timer: null,
    onMoveEnd: event => {
      if (!isFollowFrame(event)) {
        if (hub!.timer) clearTimeout(hub!.timer)
        return emit()
      }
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
    map.off('moveend', hub.onMoveEnd)
    hubs.delete(map)
  }
}
