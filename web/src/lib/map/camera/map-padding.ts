/**
 * Shared helpers for computing `fitBounds` padding on the map.
 *
 * The returned padding combines two concerns:
 *   1. Obstruction awareness — the drawer / bottom sheet / UI chrome carves
 *      an unoccluded rectangle out of the viewport. The fitted content
 *      should land inside that rectangle, so each side of the padding
 *      includes the occluded gutter on that side.
 *   2. Breathing room — a scaled margin proportional to viewport size so
 *      small screens don't surrender most of their usable area to padding
 *      while large screens don't end up with the route glued to the edges.
 *      X and Y scale independently because obstruction geometry and
 *      content shape tend to differ along each axis (side drawers are
 *      tall and narrow; bottom sheets are wide and short).
 */
export interface Rect {
  x: number
  y: number
  width: number
  height: number
}

export interface Padding {
  top: number
  right: number
  bottom: number
  left: number
}

/**
 * Re-express a viewport-space visible rect in a container's own coordinates.
 *
 * Obstruction bounds are collected with `getBoundingClientRect`, so they are
 * relative to the viewport. The map canvas, though, is a flex sibling of the
 * desktop sidebar: its origin is already inset by the sidebar's width. Handing
 * viewport coordinates to a container-sized padding calculation therefore
 * counts the sidebar twice, pushing the vanishing point right by its width —
 * and the sidebar is drag-resizable, so the error is not a fixed one.
 *
 * On mobile, where the map container fills the viewport, this is a no-op.
 */
export function toContainerRect(
  visibleArea: Rect,
  containerOrigin: { left: number; top: number },
): Rect {
  return {
    x: visibleArea.x - containerOrigin.left,
    y: visibleArea.y - containerOrigin.top,
    width: visibleArea.width,
    height: visibleArea.height,
  }
}

const MARGIN_X_FRACTION = 0.05 // 5% of viewport width per side
const MARGIN_Y_FRACTION = 0.08 // 8% of viewport height per side
const MIN_MARGIN = 16
const MAX_MARGIN = 100

export function calculateFitPadding(
  visibleArea: Rect,
  viewportWidth: number,
  viewportHeight: number,
  /** Keep only the minimum breathing room, for a visible area already cramped by obstructions. */
  tight = false,
): Padding {
  const clamp = (v: number) =>
    tight ? MIN_MARGIN : Math.max(MIN_MARGIN, Math.min(MAX_MARGIN, v))
  const marginX = clamp(viewportWidth * MARGIN_X_FRACTION)
  const marginY = clamp(viewportHeight * MARGIN_Y_FRACTION)

  const leftGutter = Math.max(0, visibleArea.x)
  const topGutter = Math.max(0, visibleArea.y)
  const rightGutter = Math.max(
    0,
    viewportWidth - (visibleArea.x + visibleArea.width),
  )
  const bottomGutter = Math.max(
    0,
    viewportHeight - (visibleArea.y + visibleArea.height),
  )

  return {
    left: leftGutter + marginX,
    top: topGutter + marginY,
    right: rightGutter + marginX,
    bottom: bottomGutter + marginY,
  }
}

/**
 * Padding that keeps the camera's vanishing point inside the unoccluded
 * rectangle. Each side is capped at half its dimension: the mobile sheet can
 * cover the whole screen, but past the midpoint it is being read, not
 * navigated, so the displayed centre should stop moving.
 */
export function roundPadding(padding: Padding): Padding {
  return {
    top: Math.round(padding.top),
    right: Math.round(padding.right),
    bottom: Math.round(padding.bottom),
    left: Math.round(padding.left),
  }
}

export function paddingEquals(a: Padding, b: Padding): boolean {
  return (
    Math.abs(a.top - b.top) < 0.5 &&
    Math.abs(a.right - b.right) < 0.5 &&
    Math.abs(a.bottom - b.bottom) < 0.5 &&
    Math.abs(a.left - b.left) < 0.5
  )
}

export function calculateCameraPadding(
  visibleArea: Rect,
  containerWidth: number,
  containerHeight: number,
): { padding: Padding; isFullyVisible: boolean } | null {
  if (!containerWidth || !containerHeight) return null

  if (
    visibleArea.width === containerWidth &&
    visibleArea.height === containerHeight
  ) {
    return {
      padding: { top: 0, bottom: 0, left: 0, right: 0 },
      isFullyVisible: true,
    }
  }

  const halfW = containerWidth / 2
  const halfH = containerHeight / 2
  const cap = (limit: number, gutter: number) =>
    Math.min(limit, Math.max(0, gutter))

  return {
    padding: {
      left: cap(halfW, visibleArea.x),
      top: cap(halfH, visibleArea.y),
      right: cap(halfW, containerWidth - (visibleArea.x + visibleArea.width)),
      bottom: cap(halfH, containerHeight - (visibleArea.y + visibleArea.height)),
    },
    isFullyVisible: false,
  }
}

/** MapLibre adds the map's own padding to a fit's, so take it back out of padding measured from the viewport. */
export function beyondMapPadding(fit: Padding, map: Partial<Padding>): Padding {
  return {
    top: Math.max(0, fit.top - (map.top ?? 0)),
    right: Math.max(0, fit.right - (map.right ?? 0)),
    bottom: Math.max(0, fit.bottom - (map.bottom ?? 0)),
    left: Math.max(0, fit.left - (map.left ?? 0)),
  }
}

/** `base` with a caller's extra margin added: one number for every side, or per side. */
export function withExtraPadding(base: Padding, extra: number | Partial<Padding> | undefined): Padding {
  const each = typeof extra === 'number' ? { top: extra, right: extra, bottom: extra, left: extra } : (extra ?? {})
  return {
    top: base.top + (each.top ?? 0),
    right: base.right + (each.right ?? 0),
    bottom: base.bottom + (each.bottom ?? 0),
    left: base.left + (each.left ?? 0),
  }
}

/**
 * How far, in pixels, the focal point moves when padding changes from `old` to `next`.
 * Moving the centre by this much keeps the scene still while the padding lands.
 */
export function paddingShift(old: Partial<Padding>, next: Padding): { dx: number; dy: number } {
  return {
    dx: (next.left - next.right - ((old.left ?? 0) - (old.right ?? 0))) / 2,
    dy: (next.top - next.bottom - ((old.top ?? 0) - (old.bottom ?? 0))) / 2,
  }
}

/** A visible area to the pixel, for telling whether it has moved. */
export function areaKey(area: Rect): string {
  return `${Math.round(area.x)}_${Math.round(area.y)}_${Math.round(area.width)}_${Math.round(area.height)}`
}

/**
 * What to do with a new padding target. Setting padding cancels gestures and eases, so it
 * waits out a held finger or a moving camera; after a fit it must not move the scene.
 */
export type PaddingStep = 'unchanged' | 'wait-for-release' | 'after-move' | 'set-in-place' | 'set'

export function paddingStep(state: {
  target: Padding
  current: Padding
  pointersHeld: boolean
  moving: boolean
  fitOwesPadding: boolean
}): PaddingStep {
  if (paddingEquals(state.target, state.current)) return 'unchanged'
  if (state.pointersHeld) return 'wait-for-release'
  if (state.moving) return 'after-move'
  return state.fitOwesPadding ? 'set-in-place' : 'set'
}
