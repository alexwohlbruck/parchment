/** How a map tool places points: under a fixed centre crosshair, or where the pointer clicks. */
export type PlacementMode = 'crosshair' | 'tap'

export interface PointerMedia {
  /** `(any-pointer: fine)`: a mouse or trackpad is attached. */
  anyFine: boolean
  /** `(pointer: coarse)`: the primary input is a finger. */
  primaryCoarse: boolean
}

/** A pen places as imprecisely as a finger once the hand covers the spot, so it counts as touch. */
export function placementModeFor(
  pointerType: string | null | undefined,
  media: PointerMedia,
): PlacementMode {
  if (pointerType === 'touch' || pointerType === 'pen') return 'crosshair'
  if (pointerType === 'mouse') return 'tap'
  if (!media.anyFine) return 'crosshair'
  return media.primaryCoarse ? 'crosshair' : 'tap'
}

/** The pointer behind a DOM event, when the browser says: Safari's `contextmenu` is a plain MouseEvent. */
export function eventPointerType(event: Event | null | undefined): string | null {
  if (!event) return null
  const { pointerType } = event as PointerEvent
  if (pointerType) return pointerType
  return event.type.startsWith('touch') ? 'touch' : null
}

export function readPointerMedia(): PointerMedia {
  const matches = (query: string) =>
    typeof matchMedia === 'function' && matchMedia(query).matches
  return {
    anyFine: matches('(any-pointer: fine)'),
    primaryCoarse: matches('(pointer: coarse)'),
  }
}
