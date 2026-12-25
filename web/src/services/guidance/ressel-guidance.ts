// Navigation on Ressel, which lays the route over bridges and draws the vehicle itself.

import { cssColorToHex } from '@/lib/color/color-convert'
import { getSegmentCaseColor, getSegmentColor } from '@/lib/directions/segment-colors'
import { maneuverIcon, MANEUVER_ICON_STROKE } from '@/lib/directions/maneuver-icon'
import { declutter } from '@/lib/guidance/declutter'
import { HAZARD_TONE_COLORS } from '@/lib/guidance/hazard-callouts'
import { hazardIcon, HAZARD_ICON_STROKE } from '@/lib/guidance/hazard-icon'
import type { NavRoute, NavSegment } from '@/lib/guidance/nav-route'
import { drawnLine, drawnOffsetMeters, drawnPoint } from '@/lib/guidance/route-line'
import { TARGET_PIXELS, type VehicleModel } from '@/lib/guidance/vehicle-indicator'
import { vehicleMesh } from '@/lib/guidance/vehicle-models'
import { CalloutMarker, type NewCalloutPin } from '@/services/guidance/callout-marker'
import type { GuidanceRoute, GuidanceVehicle, HazardBubble, TurnBubble, VehiclePlace } from '@/services/guidance/guidance-map.types'
import { ResselMarkerFacade, type ResselMapFacade } from '@/services/map/strategies/ressel-map-facade'
import type { ResselRoute, ResselRouteOptions, ResselVehicle } from '@/types/ressel.types'

/** Closest two bubbles may sit in the overview before the farther one gives way. */
const BUBBLE_SPACING_PX = 36

const pin: NewCalloutPin = (element, anchor) => new ResselMarkerFacade(element, false, anchor)
const hex = (color: string) => cssColorToHex(color) ?? color

type Levels = ResselRouteOptions['levels']

/** On a leg whose structures were looked up, whatever is not a bridge is on the ground. */
function levelsOf({ startDistance, endDistance, structures = [] }: NavSegment): Levels {
  const levels: Levels = []
  let at = startDistance
  for (const bridge of structures.filter(s => s.kind === 'bridge').sort((a, b) => a.startDistance - b.startDistance)) {
    if (bridge.startDistance > at) levels.push({ from: at, until: bridge.startDistance, on: 'ground' })
    levels.push({ from: bridge.startDistance, until: bridge.endDistance, on: 'bridge' })
    at = Math.max(at, bridge.endDistance)
  }
  if (at < endDistance) levels.push({ from: at, until: endDistance, on: 'ground' })
  return levels
}

export function resselRoute(route: NavRoute): ResselRouteOptions {
  const line = drawnLine(route)
  const lookedUp = route.segments.filter(segment => segment.structures)
  const isLookedUp = new Set(lookedUp.map(segment => segment.index))
  return {
    path: line.points.map(({ lng, lat }) => [lng, lat]),
    along: Array.from(line.cumulative),
    legs: route.segments.map(segment => ({
      until: segment.endDistance,
      color: hex(getSegmentColor(segment)),
      casing: hex(getSegmentCaseColor(segment)),
    })),
    beside: drawnOffsetMeters(route),
    levels: [
      ...lookedUp.flatMap(levelsOf),
      ...route.edges
        .filter(edge => edge.roadEnvironment === 'bridge' && !isLookedUp.has(edge.segmentIndex))
        .map(edge => ({ from: edge.startDistance, until: edge.endDistance, on: 'bridge' as const })),
    ].sort((a, b) => a.from - b.from),
    ...(lookedUp.length > 0 && { structures: lookedUp.flatMap(segment => segment.structures!) }),
  }
}

export class ResselGuidanceRoute implements GuidanceRoute {
  /** The engine's own route, once the engine is up. */
  line: ResselRoute | null = null
  private travelled = 0
  private overview = false
  private turnAt: number | null = null
  private turnText: string | null = null
  private destroyed = false
  private readonly callout: CalloutMarker
  private readonly hazards = new Map<string, { marker: CalloutMarker; at: number }>()

  constructor(private readonly map: ResselMapFacade, private route: NavRoute) {
    this.callout = new CalloutMarker(map, pin)
    map.whenUp(engine => {
      if (this.destroyed || !engine.route) return
      this.line = engine.route(resselRoute(this.route))
      this.line.progress = this.travelled
    })
    map.on('moveend', this.thin)
  }

  setRoute(route: NavRoute) {
    this.route = route
    this.travelled = 0
    this.line?.set(resselRoute(route))
    if (this.line) this.line.progress = 0
    this.showHazards([])
  }

  setOverview(overview: boolean) {
    if (overview === this.overview) return
    this.overview = overview
    if (overview) this.thin()
    else for (const { marker } of this.hazards.values()) marker.setVisible(true)
  }

  update(travelled: number, callout: TurnBubble | null, hazards: HazardBubble[]) {
    this.travelled = travelled
    if (this.line) this.line.progress = travelled
    this.turnAt = callout?.at ?? null
    this.turnText = callout?.text ?? null
    this.callout.show(callout && {
      at: drawnPoint(this.route, callout.at),
      placement: callout.side,
      icon: { ...maneuverIcon(callout.kind), stroke: MANEUVER_ICON_STROKE },
      text: callout.text,
      background: callout.color,
      foreground: '#ffffff',
    })
    this.showHazards(hazards)
  }

  private showHazards(hazards: HazardBubble[]) {
    const shown = new Set<string>()
    for (const hazard of hazards) {
      const id = `${hazard.at}|${hazard.kind}`
      shown.add(id)
      if (!this.hazards.has(id)) this.hazards.set(id, { marker: new CalloutMarker(this.map, pin), at: hazard.at })
      this.hazards.get(id)!.marker.show({
        at: drawnPoint(this.route, hazard.at),
        placement: 'above',
        icon: { d: hazardIcon(hazard.kind), stroke: HAZARD_ICON_STROKE },
        text: hazard.text,
        small: true,
        ...HAZARD_TONE_COLORS[hazard.tone],
      })
    }
    for (const [id, { marker }] of this.hazards) {
      if (shown.has(id)) continue
      marker.hide()
      this.hazards.delete(id)
    }
    this.thin()
  }

  private readonly thin = () => {
    if (!this.overview) return
    const entries = [...this.hazards.values()]
    const turn = this.turnAt == null ? [] : [this.turnAt]
    const points = [...turn, ...entries.map(({ at }) => at)].map(at => this.map.project(drawnPoint(this.route, at)))
    const kept = declutter(points, BUBBLE_SPACING_PX).slice(turn.length)
    entries.forEach(({ marker }, i) => marker.setVisible(kept[i]))
  }

  turnCalloutOnScreen() {
    const box = this.callout.bounds()
    return box && this.turnText != null ? { box, text: this.turnText } : null
  }

  // The engine lays the route on its bridges.
  setHidden() {}

  destroy() {
    this.destroyed = true
    this.map.off('moveend', this.thin)
    this.callout.hide()
    this.showHazards([])
    this.line?.remove()
    this.line = null
  }
}

export class ResselGuidanceVehicle implements GuidanceVehicle {
  private vehicle: ResselVehicle | null = null
  private wanted: { model: VehicleModel; color: string } | null = null
  private place: VehiclePlace | null = null
  private known = new Set<VehicleModel>()

  constructor(private readonly map: ResselMapFacade, private readonly line: () => ResselRoute | null) {}

  show(model: VehicleModel | null, color: string) {
    this.wanted = model && { model, color: hex(color) }
    if (!model) {
      this.vehicle?.remove()
      this.vehicle = null
      return
    }
    this.map.whenUp(engine => {
      if (!this.wanted || !engine.vehicle || !engine.addVehicleModel) return
      const { model, color } = this.wanted
      if (!this.known.has(model)) {
        const { vertices, length, width } = vehicleMesh(model)
        engine.addVehicleModel(model, { vertices, length, width, pixels: TARGET_PIXELS[model] })
        this.known.add(model)
      }
      if (this.vehicle) this.vehicle.set({ model, color })
      else this.vehicle = engine.vehicle({ model, color })
      if (this.place) this.move(this.place)
    })
  }

  move(place: VehiclePlace) {
    this.place = place
    if (!this.vehicle) return
    const { lng, lat, bearing, along } = place
    const route = this.line()
    this.vehicle.pose = {
      at: { lon: lng, lat },
      heading: bearing,
      ...(route && along !== undefined && { route, along }),
    }
  }
}
