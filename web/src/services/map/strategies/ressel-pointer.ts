import type { LngLat } from '@/types/map.types'
import type { ScreenPoint } from '@/types/ressel.types'

export interface MapPointerEvent {
  point: ScreenPoint
  lngLat: LngLat
  /** The fingers on the map; the pointer alone for a mouse. */
  points: ScreenPoint[]
  originalEvent: Event
  /** On a press: the map does not move with it. */
  preventDefault(): void
}

interface PointerHost {
  hears(type: string): boolean
  emit(type: string, event: MapPointerEvent): void
  unproject(point: ScreenPoint): LngLat | null
  /** The layers somebody listens to, and those of them at a point. */
  hoverLayers(): Set<string>
  layersAt(point: ScreenPoint): Set<string>
  emitLayer(type: 'mouseenter' | 'mousemove' | 'mouseleave', layer: string, event: MapPointerEvent): void
  holdStill(still: boolean): void
}

const NAMES = {
  mouse: { pointerdown: 'mousedown', pointermove: 'mousemove', pointerup: 'mouseup', pointercancel: 'mouseup' },
  touch: { pointerdown: 'touchstart', pointermove: 'touchmove', pointerup: 'touchend', pointercancel: 'touchcancel' },
} as const

/** MapLibre's mouse and touch events, and those of its layers, from a canvas's own. */
export function watchPointer(canvas: HTMLCanvasElement, host: PointerHost): () => void {
  const listening = new AbortController()
  const fingers = new Map<number, ScreenPoint>()
  const over = new Set<string>()
  let held: number | null = null
  let frame = 0

  function eventOf(event: MouseEvent, prevented?: () => void): MapPointerEvent | null {
    const { left, top } = canvas.getBoundingClientRect()
    const point = { x: event.clientX - left, y: event.clientY - top }
    const lngLat = host.unproject(point)
    return lngLat && { point, lngLat, points: fingers.size ? [...fingers.values()] : [point], originalEvent: event, preventDefault: () => prevented?.() }
  }

  function hover(event: MapPointerEvent) {
    const wanted = host.hoverLayers()
    if (!wanted.size && !over.size) return
    const now = wanted.size ? host.layersAt(event.point) : new Set<string>()
    for (const layer of [...over]) {
      if (now.has(layer)) continue
      over.delete(layer)
      host.emitLayer('mouseleave', layer, event)
    }
    for (const layer of now) {
      if (!wanted.has(layer)) continue
      if (!over.has(layer)) {
        over.add(layer)
        host.emitLayer('mouseenter', layer, event)
      }
      host.emitLayer('mousemove', layer, event)
    }
  }

  const onPointer = (event: PointerEvent) => {
    const touch = event.pointerType === 'touch'
    const kind = event.type as keyof typeof NAMES.mouse
    if (touch) {
      if (kind === 'pointerdown' || (kind === 'pointermove' && fingers.has(event.pointerId))) {
        fingers.set(event.pointerId, { x: event.offsetX, y: event.offsetY })
      } else if (kind !== 'pointermove') fingers.delete(event.pointerId)
    }
    const type = NAMES[touch ? 'touch' : 'mouse'][kind]
    if (host.hears(type)) {
      const told = eventOf(event, kind === 'pointerdown' ? () => {
        held = event.pointerId
        host.holdStill(true)
      } : undefined)
      if (told) host.emit(type, told)
    }
    if ((kind === 'pointerup' || kind === 'pointercancel') && held === event.pointerId) {
      held = null
      host.holdStill(false)
    }
    // What is under the pointer is asked for once a frame, and not while something is dragged.
    if (kind !== 'pointermove' || touch || event.buttons || !host.hoverLayers().size) return
    cancelAnimationFrame(frame)
    frame = requestAnimationFrame(() => {
      const told = !listening.signal.aborted && eventOf(event)
      if (told) hover(told)
    })
  }
  for (const type of Object.keys(NAMES.mouse)) {
    canvas.addEventListener(type, onPointer as EventListener, { signal: listening.signal })
  }

  canvas.addEventListener('pointerleave', event => {
    if (event.pointerType === 'touch') return
    cancelAnimationFrame(frame)
    const told = eventOf(event) ?? { point: { x: 0, y: 0 }, lngLat: { lng: 0, lat: 0 }, points: [], originalEvent: event, preventDefault() {} }
    for (const layer of over) host.emitLayer('mouseleave', layer, told)
    over.clear()
    host.emit('mouseout', told)
  }, { signal: listening.signal })

  canvas.addEventListener('dblclick', event => {
    const told = eventOf(event)
    if (told) host.emit('dblclick', told)
  }, { signal: listening.signal })

  return () => {
    cancelAnimationFrame(frame)
    listening.abort()
  }
}
