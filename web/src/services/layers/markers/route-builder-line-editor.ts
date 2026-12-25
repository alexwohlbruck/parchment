/**
 * Drag the route builder's line to add a via-point. Hovering the line shows a
 * handle where the point would go; pressing and dragging pulls a new point out
 * of the leg underneath, dropped in between that leg's two waypoints.
 */

import { useRouteBuilderStore } from '@/stores/library/route-builder.store'
import { useRouteBuilderService } from '@/services/library/route-builder.service'
import { getTravelModeColor } from '@/lib/directions/travel-mode-colors'
import { nearestLeg, splitLegs } from '@/lib/library/route-legs'
import type { MapStrategy } from '@/services/map/strategies/map-strategy'

export const HIT_LAYER_ID = 'route-builder-line-hit'
const GHOST_SOURCE_ID = 'route-builder-ghost'
const GHOST_POINT_LAYER_ID = 'route-builder-ghost-point'
const GHOST_LINE_LAYER_ID = 'route-builder-ghost-line'

/** Near an existing handle the handle wins: dragging it moves that point instead. */
const HANDLE_CLEARANCE_PX = 16
const DRAG_THRESHOLD_PX = 4

type Coord = [number, number]
interface ScreenPoint { x: number; y: number }
interface PointerEvent {
  point: ScreenPoint
  lngLat: { lng: number; lat: number }
  points?: unknown[]
  originalEvent: Event
  preventDefault(): void
}

interface Drag {
  leg: number
  start: ScreenPoint
  at: Coord
  moved: boolean
}

export class RouteBuilderLineEditor {
  private store = useRouteBuilderStore()
  private builder = useRouteBuilderService()
  private drag: Drag | null = null
  private ownsCursor = false

  constructor(private map: MapStrategy) {}

  private get m(): any {
    return this.map.mapInstance
  }

  initialize() {
    this.m.on('mousemove', this.onHover)
    this.m.on('mouseout', this.hideGhost)
    this.m.on('mousedown', this.onPress)
    this.m.on('touchstart', this.onPress)
  }

  destroy() {
    this.endDrag()
    const m = this.m
    if (!m) return
    m.off('mousemove', this.onHover)
    m.off('mouseout', this.hideGhost)
    m.off('mousedown', this.onPress)
    m.off('touchstart', this.onPress)
    try {
      if (m.getLayer(GHOST_LINE_LAYER_ID)) m.removeLayer(GHOST_LINE_LAYER_ID)
      if (m.getLayer(GHOST_POINT_LAYER_ID)) m.removeLayer(GHOST_POINT_LAYER_ID)
      if (m.getSource(GHOST_SOURCE_ID)) m.removeSource(GHOST_SOURCE_ID)
    } catch {
      // the style may already be gone
    }
  }

  private editable(): boolean {
    return this.store.isActive && !this.store.readOnly && this.store.waypoints.length >= 2
  }

  private legs(): Coord[][] {
    const { segments, waypoints, geometry } = this.store
    return segments.length === waypoints.length - 1
      ? segments.map(s => s.geometry)
      : splitLegs(geometry, waypoints)
  }

  private hitAt(point: ScreenPoint) {
    const m = this.m
    if (!m.getLayer(HIT_LAYER_ID)) return null
    if (!m.queryRenderedFeatures([point.x, point.y], { layers: [HIT_LAYER_ID] }).length) return null
    const target = m.unproject([point.x, point.y])
    const hit = nearestLeg(this.legs(), [target.lng, target.lat])
    if (!hit) return null
    const onScreen = m.project(hit.point)
    const nearHandle = this.store.waypoints.some(w => {
      const p = m.project([w.lng, w.lat])
      return Math.hypot(p.x - onScreen.x, p.y - onScreen.y) < HANDLE_CLEARANCE_PX
    })
    return nearHandle ? null : hit
  }

  private onHover = (e: PointerEvent) => {
    if (this.drag) return
    const hit = this.editable() ? this.hitAt(e.point) : null
    if (!hit) {
      this.hideGhost()
      return
    }
    this.showGhost(hit.point)
    this.setCursor('grab')
  }

  private onPress = (e: PointerEvent) => {
    if (!this.editable() || this.drag) return
    if (e.points && e.points.length > 1) return
    const target = e.originalEvent.target as Element | null
    if (target?.closest?.('.maplibregl-marker')) return
    const hit = this.hitAt(e.point)
    if (!hit) return
    e.preventDefault()
    this.drag = { leg: hit.leg, start: e.point, at: hit.point, moved: false }
    this.showGhost(hit.point)
    this.setCursor('grabbing')
    const m = this.m
    m.on('mousemove', this.onDragMove)
    m.on('touchmove', this.onDragMove)
    m.once('mouseup', this.onDrop)
    m.once('touchend', this.onDrop)
    m.once('touchcancel', this.cancelDrag)
  }

  private onDragMove = (e: PointerEvent) => {
    const drag = this.drag
    if (!drag) return
    if (!drag.moved && Math.hypot(e.point.x - drag.start.x, e.point.y - drag.start.y) < DRAG_THRESHOLD_PX) return
    drag.moved = true
    drag.at = [e.lngLat.lng, e.lngLat.lat]
    const from = this.store.waypoints[drag.leg]
    const to = this.store.waypoints[drag.leg + 1]
    this.showGhost(drag.at, from && to ? [[from.lng, from.lat], drag.at, [to.lng, to.lat]] : undefined)
  }

  private onDrop = () => {
    const drag = this.drag
    this.endDrag()
    if (drag?.moved) {
      this.builder.insertWaypointAt(drag.leg + 1, { lng: drag.at[0], lat: drag.at[1] })
    }
  }

  private cancelDrag = () => this.endDrag()

  private endDrag() {
    const m = this.m
    if (m) {
      m.off('mousemove', this.onDragMove)
      m.off('touchmove', this.onDragMove)
      m.off('mouseup', this.onDrop)
      m.off('touchend', this.onDrop)
      m.off('touchcancel', this.cancelDrag)
    }
    this.drag = null
    this.hideGhost()
  }

  private showGhost(point: Coord, preview?: Coord[]) {
    const m = this.m
    if (!m?.style?._loaded && !m?.overlays) return
    const features: object[] = [
      { type: 'Feature', properties: {}, geometry: { type: 'Point', coordinates: point } },
    ]
    if (preview) {
      features.push({ type: 'Feature', properties: {}, geometry: { type: 'LineString', coordinates: preview } })
    }
    const data = { type: 'FeatureCollection', features }
    const source = m.getSource(GHOST_SOURCE_ID)
    if (source) source.setData(data)
    else m.addSource(GHOST_SOURCE_ID, { type: 'geojson', data })

    const color = getTravelModeColor(this.store.mode)
    if (!m.getLayer(GHOST_LINE_LAYER_ID)) {
      m.addLayer({
        id: GHOST_LINE_LAYER_ID,
        type: 'line',
        source: GHOST_SOURCE_ID,
        filter: ['==', ['geometry-type'], 'LineString'],
        layout: { 'line-join': 'round', 'line-cap': 'round' },
        paint: { 'line-color': color, 'line-width': 3, 'line-opacity': 0.7, 'line-dasharray': [1.5, 1.5] },
      })
    }
    if (!m.getLayer(GHOST_POINT_LAYER_ID)) {
      m.addLayer({
        id: GHOST_POINT_LAYER_ID,
        type: 'circle',
        source: GHOST_SOURCE_ID,
        filter: ['==', ['geometry-type'], 'Point'],
        paint: {
          'circle-radius': 7,
          'circle-color': '#ffffff',
          'circle-stroke-color': color,
          'circle-stroke-width': 2.5,
        },
      })
    }
    m.setPaintProperty(GHOST_LINE_LAYER_ID, 'line-color', color)
    m.setPaintProperty(GHOST_POINT_LAYER_ID, 'circle-stroke-color', color)
  }

  private hideGhost = () => {
    if (this.drag) return
    const source = this.m?.getSource?.(GHOST_SOURCE_ID)
    source?.setData({ type: 'FeatureCollection', features: [] })
    this.setCursor(null)
  }

  private setCursor(cursor: 'grab' | 'grabbing' | null) {
    const canvas = this.m?.getCanvas?.()
    if (!canvas) return
    if (cursor) {
      canvas.style.cursor = cursor
      this.ownsCursor = true
    } else if (this.ownsCursor) {
      canvas.style.cursor = ''
      this.ownsCursor = false
    }
  }
}
