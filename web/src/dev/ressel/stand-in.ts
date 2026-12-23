import type { LngLat } from '@/types/map.types'
import type {
  Insets,
  ResselBounds,
  ResselCameraState,
  ResselEvents,
  ResselHit,
  ResselMap,
  ResselMarker,
  ResselMarkerState,
  ResselOptions,
  ScreenPoint,
} from '@/types/ressel.types'
import { projectLngLat, unprojectPoint, zoomToFit } from '@/lib/map/immersive/immersive-camera'

const TAP_REACH_PX = 24
const TAP_TOLERANCE_PX = 6
const LONG_PRESS_MS = 500
const NO_INSETS: Insets = { top: 0, right: 0, bottom: 0, left: 0 }

const PLACES: ResselHit[] = [
  { kind: 'place', key: 'way/34633854', name: 'Empire State Building', at: { lng: -73.98566, lat: 40.74844 }, osm: { type: 'way', id: '34633854' } },
  { kind: 'place', key: 'way/5013364', name: 'Eiffel Tower', at: { lng: 2.29448, lat: 48.85826 }, osm: { type: 'way', id: '5013364' } },
]

/** A graticule and two landmarks behind the engine's interface, to run the app's side of it without the engine. */
export async function open(canvas: HTMLCanvasElement, options: ResselOptions): Promise<ResselMap> {
  let state = options.camera
  let covered = NO_INSETS
  let look = options.look
  let frame = 0
  let easing = 0
  const listeners: { [K in keyof ResselEvents]: Set<(event: ResselEvents[K]) => void> } = {
    camera: new Set(),
    tap: new Set(),
    press: new Set(),
  }
  const markers = new Set<() => void>()
  const stopped = new AbortController()

  const viewport = () => ({ width: canvas.clientWidth, height: canvas.clientHeight || 1 })
  const shift = () => ({ x: (covered.left - covered.right) / 2, y: (covered.top - covered.bottom) / 2 })

  const toScreen = (at: LngLat): ScreenPoint | null => {
    const point = projectLngLat(at, state, viewport())
    return point && { x: point.x + shift().x, y: point.y + shift().y }
  }
  const toPlace = ({ x, y }: ScreenPoint) => unprojectPoint({ x: x - shift().x, y: y - shift().y }, state, viewport())

  function visibleArea(): ResselBounds {
    const { width, height } = viewport()
    const corners = [[0, 0], [width, 0], [0, height], [width, height]].map(([x, y]) => toPlace({ x, y }) ?? state.center)
    const lngs = corners.map(c => c.lng)
    const lats = corners.map(c => c.lat)
    return { west: Math.min(...lngs), east: Math.max(...lngs), south: Math.min(...lats), north: Math.max(...lats) }
  }

  function draw() {
    frame = 0
    const { width, height } = viewport()
    const ratio = devicePixelRatio || 1
    canvas.width = width * ratio
    canvas.height = height * ratio
    const context = canvas.getContext('2d')
    if (!context) return
    context.scale(ratio, ratio)
    context.fillStyle = look.dark ? '#1c2530' : '#eef2ec'
    context.fillRect(0, 0, width, height)
    context.strokeStyle = look.dark ? '#33414f' : '#c9d3c4'
    context.fillStyle = look.dark ? '#d5dde5' : '#33414f'
    context.font = '12px sans-serif'
    const step = 360 / 2 ** Math.floor(state.zoom + 2)
    const { west, east, south, north } = visibleArea()
    const line = (from: LngLat, to: LngLat) => {
      const [a, b] = [toScreen(from), toScreen(to)]
      if (!a || !b) return
      context.beginPath()
      context.moveTo(a.x, a.y)
      context.lineTo(b.x, b.y)
      context.stroke()
    }
    for (let lng = Math.ceil(west / step) * step; lng <= east; lng += step) line({ lng, lat: south }, { lng, lat: north })
    for (let lat = Math.ceil(south / step) * step; lat <= north; lat += step) line({ lng: west, lat }, { lng: east, lat })
    if (!look.labels.places) return
    for (const place of PLACES) {
      const point = toScreen(place.at)
      if (!point) continue
      context.fillRect(point.x - 4, point.y - 4, 8, 8)
      context.fillText(place.name!, point.x + 8, point.y + 4)
    }
  }

  const redraw = () => {
    for (const place of markers) place()
    frame ||= requestAnimationFrame(draw)
  }

  function emit<K extends keyof ResselEvents>(event: K, data: ResselEvents[K]) {
    for (const listener of [...listeners[event]]) listener(data)
  }

  function move(to: Partial<ResselCameraState>, cause: ResselEvents['camera']['cause']) {
    state = { ...state, ...to }
    redraw()
    emit('camera', { camera: state, cause })
  }

  function ease(to: Partial<ResselCameraState>, seconds = 1) {
    cancelAnimationFrame(easing)
    if (seconds <= 0) return move(to, 'app')
    const from = state
    const start = performance.now()
    const mix = (a: number, b: number | undefined, t: number) => (b === undefined ? a : a + (b - a) * t)
    const tick = () => {
      const t = Math.min((performance.now() - start) / (seconds * 1000), 1)
      const eased = t * (2 - t)
      move({
        center: { lng: mix(from.center.lng, to.center?.lng, eased), lat: mix(from.center.lat, to.center?.lat, eased) },
        zoom: mix(from.zoom, to.zoom, eased),
        bearing: mix(from.bearing, to.bearing, eased),
        pitch: mix(from.pitch, to.pitch, eased),
      }, 'animation')
      if (t < 1) easing = requestAnimationFrame(tick)
    }
    easing = requestAnimationFrame(tick)
  }

  let pointer: { start: ScreenPoint; last: ScreenPoint; dragged: boolean; press: ReturnType<typeof setTimeout> } | null = null
  const at = (event: MouseEvent): ScreenPoint => {
    const rect = canvas.getBoundingClientRect()
    return { x: event.clientX - rect.left, y: event.clientY - rect.top }
  }
  const press = (screen: ScreenPoint, kind: 'touch' | 'pen' | 'mouse') => {
    const place = toPlace(screen)
    if (place) emit('press', { at: place, screen, pointer: kind })
  }
  const listen = <K extends keyof HTMLElementEventMap>(type: K, handler: (event: HTMLElementEventMap[K]) => void) =>
    canvas.addEventListener(type, handler, { signal: stopped.signal, passive: false })

  listen('pointerdown', event => {
    if (event.button !== 0) return
    cancelAnimationFrame(easing)
    canvas.setPointerCapture(event.pointerId)
    const start = at(event)
    const wait = setTimeout(() => {
      if (!pointer || pointer.dragged || event.pointerType === 'mouse') return
      pointer = null
      press(start, event.pointerType as 'touch' | 'pen')
    }, LONG_PRESS_MS)
    pointer = { start, last: start, dragged: false, press: wait }
  })
  listen('pointermove', event => {
    if (!pointer) return
    const point = at(event)
    pointer.dragged ||= Math.hypot(point.x - pointer.start.x, point.y - pointer.start.y) > TAP_TOLERANCE_PX
    if (!pointer.dragged) return
    const { x, y } = shift()
    const { width, height } = viewport()
    const center = toPlace({ x: width / 2 + x + pointer.last.x - point.x, y: height / 2 + y + pointer.last.y - point.y })
    pointer.last = point
    if (center) move({ center }, 'person')
  })
  listen('pointerup', event => {
    if (!pointer) return
    clearTimeout(pointer.press)
    const { dragged } = pointer
    pointer = null
    const screen = at(event)
    const place = toPlace(screen)
    if (dragged || !place) return
    const hits = PLACES.filter(({ at: spot }) => {
      const point = toScreen(spot)
      return point && Math.hypot(point.x - screen.x, point.y - screen.y) <= TAP_REACH_PX
    })
    emit('tap', { hits, at: place, screen })
  })
  listen('pointercancel', () => {
    if (pointer) clearTimeout(pointer.press)
    pointer = null
  })
  listen('contextmenu', event => {
    event.preventDefault()
    press(at(event), 'mouse')
  })
  listen('wheel', event => {
    event.preventDefault()
    move({ zoom: Math.max(0, Math.min(22, state.zoom - event.deltaY / 400)) }, 'person')
  })

  function attach(element: HTMLElement, initial: Partial<ResselMarkerState> & { at: LngLat }): ResselMarker {
    let marker = initial
    element.style.position = 'absolute'
    element.style.left = element.style.top = '0'
    canvas.parentElement!.appendChild(element)
    const place = () => {
      const point = toScreen(marker.at)
      element.style.visibility = point ? '' : 'hidden'
      if (!point) return
      const { x, y } = marker.offset ?? { x: 0, y: 0 }
      const turn = (marker.heading ?? 0) - (marker.turnsWith === 'map' ? state.bearing : 0)
      const lift = marker.anchor === 'bottom' ? '-100%' : '-50%'
      element.style.transform = `translate(${point.x + x}px, ${point.y + y}px) translate(-50%, ${lift}) rotate(${turn}deg)`
    }
    markers.add(place)
    place()
    return {
      get at() { return marker.at },
      set(change) {
        marker = { ...marker, ...change }
        place()
      },
      on: () => () => {},
      remove() {
        markers.delete(place)
        element.remove()
      },
    }
  }

  redraw()

  return {
    camera: {
      get state() { return state },
      get covered() { return covered },
      jump(to) {
        cancelAnimationFrame(easing)
        move(to, 'app')
      },
      ease: (to, { seconds } = {}) => ease(to, seconds),
      show(what, { margin, maxZoom = 22, bearing = state.bearing, pitch = state.pitch, seconds } = {}) {
        if ('lng' in what) return ease({ center: what, zoom: Math.min(maxZoom, 16), bearing, pitch }, seconds)
        const box = { minLng: what.west, minLat: what.south, maxLng: what.east, maxLat: what.north }
        const padding = { ...NO_INSETS, ...margin }
        const zoom = Math.min(zoomToFit(box, viewport(), {
          top: padding.top + covered.top,
          right: padding.right + covered.right,
          bottom: padding.bottom + covered.bottom,
          left: padding.left + covered.left,
        }), maxZoom)
        const middle = { lng: (what.west + what.east) / 2, lat: (what.south + what.north) / 2 }
        const { width, height } = viewport()
        const center = unprojectPoint(
          { x: (width + padding.right - padding.left) / 2, y: (height + padding.bottom - padding.top) / 2 },
          { center: middle, zoom, bearing, pitch },
          viewport(),
        )
        ease({ center: center ?? middle, zoom, bearing, pitch }, seconds)
      },
      setCovered(change) {
        covered = { ...covered, ...change }
        redraw()
        emit('camera', { camera: state, cause: 'app' })
      },
    },
    on(event, listener) {
      listeners[event].add(listener)
      return () => listeners[event].delete(listener)
    },
    setLook(change) {
      look = { ...look, ...change }
      redraw()
    },
    setLanguage() {},
    attach,
    toScreen,
    toPlace,
    visibleArea,
    resize: redraw,
    destroy() {
      stopped.abort()
      cancelAnimationFrame(easing)
      cancelAnimationFrame(frame)
      markers.clear()
    },
  }
}
