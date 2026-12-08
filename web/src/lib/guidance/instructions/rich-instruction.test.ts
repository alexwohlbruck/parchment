import { describe, expect, test } from 'vitest'
import type { RouteEdgeSegment, RouteHazardKind, RouteInstruction } from '@/types/directions.types'
import type { LaneArrow, LanePlan } from '../lanes'
import { buildNavRoute, type NavRoute, type NavSegmentInput } from '../nav-route'
import { polyline, translator } from '@/test/fixtures/guidance/nav-routes'
import { chained, departure, richInstruction, type InstructionContext } from './rich-instruction'
import { bannerCue, bannerTitle, voiceText } from './instruction-text'
import type { Action, RichInstruction } from './instruction.types'
import en from '@/lib/i18n/en-US.json'
import es from '@/lib/i18n/es-ES.json'

const t = translator(en)
const tEs = translator(es)

/** 600 m north on Tryon, right onto Trade, 400 m east, left onto College, 500 m north. */
const geometry = polyline([
  [0, 600],
  [90, 400],
  [0, 500],
])

type Step = Partial<RouteInstruction>

interface CityOptions {
  hazards?: [RouteHazardKind, number][]
  edges?: Partial<RouteEdgeSegment>[]
  right?: Step
  left?: Step
  mode?: string
}

function city({ hazards = [], edges = [], right = {}, left = {}, mode = 'driving' }: CityOptions = {}): NavRoute {
  const input: NavSegmentInput = {
    mode,
    geometry,
    instructions: [
      { type: 'start', text: '', coordinate: geometry[0], distance: 600, duration: 60, streetName: 'Tryon Street' },
      { type: 'turn', modifier: 'right', text: '', coordinate: geometry[60], distance: 400, duration: 40, streetName: 'Trade Street', ...right },
      { type: 'turn', modifier: 'left', text: '', coordinate: geometry[100], distance: 500, duration: 50, streetName: 'College Street', ...left },
      { type: 'destination', text: '', coordinate: geometry[150], distance: 0, duration: 0 },
    ],
    hazards: hazards.map(([kind, s]) => ({ kind, severity: 'low' as const, startDistance: s, coordinate: geometry[0] })),
    edgeSegments: edges.map(e => ({ startDistance: 0, endDistance: 0, ...e })),
  }
  return buildNavRoute([input])
}

const turnRight = (route: NavRoute, context: Partial<InstructionContext> = {}) =>
  richInstruction(route, route.steps[1], { from: 300, speed: 12, ...context })

const plan = (...lanes: [LaneArrow[], boolean][]): LanePlan => ({
  lanes: lanes.map(([arrows, valid]) => ({ arrows, valid, recommended: false })),
})

describe('landmark anchors', () => {
  test('a light at the turn', () => {
    expect(voiceText(turnRight(city({ hazards: [['traffic_signals', 596]] })), t)).toBe('At the light, turn right onto Trade Street')
  })

  test('counts lights from the traveller', () => {
    const route = city({ hazards: [['traffic_signals', 420], ['traffic_signals', 596]] })
    expect(voiceText(turnRight(route), t)).toBe('At the second light, turn right onto Trade Street')
    expect(voiceText(turnRight(route, { from: 450 }), t)).toBe('At the light, turn right onto Trade Street')
  })

  test('a light just before the turn', () => {
    expect(voiceText(turnRight(city({ hazards: [['traffic_signals', 530]] })), t)).toBe('After the light, turn right onto Trade Street')
  })

  test('counts the lights to pass before the turn', () => {
    const route = city({ hazards: [['traffic_signals', 350], ['traffic_signals', 450], ['traffic_signals', 530]] })
    expect(voiceText(turnRight(route), t)).toBe('After the third light, turn right onto Trade Street')
    expect(voiceText(turnRight(route), tEs)).toBe('Después del tercer semáforo, gira a la derecha hacia Trade Street')
    expect(voiceText(turnRight(route, { from: 470 }), t)).toBe('After the light, turn right onto Trade Street')
    const many = city({ hazards: [['traffic_signals', 150], ['traffic_signals', 250], ['traffic_signals', 350], ['traffic_signals', 450], ['traffic_signals', 530]] })
    expect(turnRight(many, { from: 100 }).anchor?.kind).not.toBe('traffic_signals')
  })

  test('never names one of two lights close together', () => {
    expect(turnRight(city({ hazards: [['traffic_signals', 565], ['traffic_signals', 596]] })).anchor).toBeUndefined()
    const uncountable = city({ hazards: [['traffic_signals', 400], ['traffic_signals', 430], ['traffic_signals', 596]] })
    expect(turnRight(uncountable).anchor?.kind).not.toBe('traffic_signals')
  })

  test('stop and yield signs', () => {
    expect(voiceText(turnRight(city({ hazards: [['stop', 598]] })), t)).toBe('At the stop sign, turn right onto Trade Street')
    expect(voiceText(turnRight(city({ hazards: [['give_way', 540]] })), t)).toBe('After the yield sign, turn right onto Trade Street')
  })

  test('walkers are not told about stop signs', () => {
    expect(turnRight(city({ mode: 'walking', hazards: [['stop', 598]] }), { speed: 1.4 }).anchor).toBeUndefined()
  })

  test('a bridge that ends just before the turn', () => {
    const route = city({ edges: [{ startDistance: 400, endDistance: 540, roadEnvironment: 'bridge' }] })
    expect(voiceText(turnRight(route), t)).toBe('After the bridge, turn right onto Trade Street')
  })

  test('the intersection just ahead, when the turn is past it', () => {
    const route = city({ hazards: [['traffic_signals', 470]] })
    expect(voiceText(turnRight(route, { from: 420 }), t)).toBe('Go past this intersection, then turn right onto Trade Street')
  })

  test('an overpass just before the turn', () => {
    const route = city({ edges: [{ startDistance: 520, endDistance: 530, overpass: 'road' }] })
    expect(voiceText(turnRight(route), t)).toBe('Go under the overpass, then turn right onto Trade Street')
    expect(voiceText(turnRight(route), tEs)).toBe('Pasa por debajo del paso elevado y luego gira a la derecha hacia Trade Street')
    expect(bannerCue(turnRight(route), t)).toBe('After the overpass')
  })

  test('never names one of two overpasses before the turn', () => {
    const route = city({ edges: [{ startDistance: 420, endDistance: 430, overpass: 'rail' }, { startDistance: 520, endDistance: 530, overpass: 'road' }] })
    expect(turnRight(route).anchor).toBeUndefined()
  })

  test('prefers the light the turn is at over a bridge before it', () => {
    const route = city({ hazards: [['traffic_signals', 596]], edges: [{ startDistance: 400, endDistance: 540, roadEnvironment: 'bridge' }] })
    expect(turnRight(route).anchor).toMatchObject({ kind: 'traffic_signals', relation: 'at' })
  })
})

describe('road shape', () => {
  test('a fork', () => {
    const route = city({ right: { type: 'continue', modifier: 'slight-right' } })
    expect(voiceText(turnRight(route), t)).toBe('At the fork, bear right onto Trade Street')
  })

  test('the end of the road, where no lane goes straight on', () => {
    const route = city()
    const lanes = plan([['left'], false], [['right'], true])
    expect(voiceText(turnRight(route, { lanes }), t, { lanes: false })).toBe('At the end of the road, turn right onto Trade Street')
  })

  test('straight on to stay on the same road', () => {
    const route = city({ right: { type: 'continue', modifier: 'straight', streetName: 'Tryon Street' } })
    expect(voiceText(turnRight(route), t)).toBe('Continue straight to stay on Tryon Street')
  })
})

describe('lanes', () => {
  test('one lane, counted from the nearer edge', () => {
    const lanes = plan([['through'], false], [['through'], false], [['right'], true], [['right', 'through'], false])
    expect(voiceText(turnRight(city(), { lanes }), t)).toBe('Use the second lane from the right to turn right onto Trade Street')
  })

  test('a pair of lanes on one side', () => {
    const lanes = plan([['through', 'right'], true], [['right'], true], [['through'], false])
    expect(voiceText(turnRight(city(), { lanes }), t)).toBe('Use either of the two left lanes to turn right onto Trade Street')
  })

  test('the middle lane', () => {
    const lanes = plan([['left'], false], [['through', 'right'], true], [['right', 'through'], false])
    expect(voiceText(turnRight(city(), { lanes }), t)).toBe('Use the middle lane to turn right onto Trade Street')
  })
})

describe('signs and exits', () => {
  test('a numbered exit toward its destination', () => {
    const route = city({ right: { type: 'continue', modifier: 'slight-right', exitRef: '12', destination: 'Brooklyn', streetName: undefined } })
    const instruction = turnRight(route)
    expect(voiceText(instruction, t)).toBe('Take exit 12 toward Brooklyn')
    expect(bannerCue(instruction, t)).toBe('Exit 12 · Brooklyn')
  })

  test('an unnumbered exit off a motorway', () => {
    const route = city({
      right: { type: 'continue', modifier: 'slight-right', streetName: undefined },
      edges: [{ startDistance: 0, endDistance: 600, roadClass: 'motorway' }, { startDistance: 600, endDistance: 1000, roadClass: 'motorway_link' }],
    })
    expect(voiceText(turnRight(route), t)).toBe('Take the exit on the right')
  })

  test('keeping to one side, following the signs', () => {
    const route = city({ right: { type: 'continue', modifier: 'slight-right', destination: 'Downtown' } })
    expect(voiceText(turnRight(route), t)).toBe('Keep right, following signs for Downtown')
  })
})

describe('chained maneuvers', () => {
  test('a second turn right after the first', () => {
    const route = city()
    const first = richInstruction(route, route.steps[1], { from: 580, speed: 12 })
    const next = richInstruction(route, route.steps[2], { from: 600, speed: 12 })
    expect(voiceText(chained(first, next, 30, 12), t)).toBe('Turn right onto Trade Street, then immediately turn left onto College Street')
    expect(voiceText(chained(first, next, 300, 12), t)).toBe('Turn right onto Trade Street, then turn left onto College Street')
  })

  test('a keep straight after a turn', () => {
    const route = city({ left: { type: 'continue', modifier: 'slight-left', streetName: 'Trade Street' } })
    const first = richInstruction(route, route.steps[1], { from: 580, speed: 12 })
    const next = richInstruction(route, route.steps[2], { from: 600, speed: 12 })
    expect(voiceText(chained(first, next, 30, 12), t)).toBe('After turning right, keep left to stay on Trade Street')
  })
})

describe('roundabouts', () => {
  function roundabout(legs: [number, number][], exitNumber: number) {
    const points = polyline(legs)
    return buildNavRoute([{
      mode: 'driving',
      geometry: points,
      instructions: [
        { type: 'start', text: '', coordinate: points[0], distance: 300, duration: 30 },
        { type: 'roundabout', text: '', coordinate: points[30], distance: 40, duration: 8, exitNumber, streetName: 'Main Street' },
        { type: 'destination', text: '', coordinate: points.at(-1)!, distance: 0, duration: 0 },
      ],
    }])
  }

  test('the exit to take, by its ordinal', () => {
    const route = roundabout([[0, 300], [45, 20], [90, 20], [90, 300]], 3)
    const instruction = richInstruction(route, route.steps[1], { from: 100, speed: 10 })
    expect(voiceText(instruction, t)).toBe('Enter the roundabout and take the third exit onto Main Street')
    expect(voiceText(instruction, tEs)).toBe('Entra en la rotonda y toma la tercera salida hacia Main Street')
  })

  test('straight through', () => {
    const route = roundabout([[0, 300], [40, 20], [-40, 20], [0, 300]], 2)
    expect(voiceText(richInstruction(route, route.steps[1], { from: 100, speed: 10 }), t)).toBe('Continue straight through the roundabout')
  })
})

describe('arrival', () => {
  const route = city()
  const arrive = (context: Partial<InstructionContext>) => richInstruction(route, route.steps[3], { from: 1400, speed: 10, ...context })

  test('the side the destination is on', () => {
    expect(voiceText(arrive({ destinationSide: 'left' }), t)).toBe('You have arrived. Your destination is on the left')
  })

  test('welcomes the traveller home', () => {
    expect(voiceText(arrive({ home: true, destinationSide: 'right' }), t)).toBe('Welcome home. Your destination is on the right')
    expect(voiceText(arrive({ home: true }), tEs)).toBe('Bienvenido a casa')
  })
})

describe('on foot', () => {
  const walk = (options: CityOptions) => city({ mode: 'walking', ...options })
  const step = (route: NavRoute) => richInstruction(route, route.steps[1], { from: 560, speed: 1.4 })
  /** 1200 m north along a path, with a step straight on at 600 m. */
  const ahead = (edges: Partial<RouteEdgeSegment>[], streetName?: string) => {
    const line = polyline([[0, 1200]])
    return buildNavRoute([{
      mode: 'walking',
      geometry: line,
      instructions: [
        { type: 'start', text: '', coordinate: line[0], distance: 600, duration: 430 },
        { type: 'continue', modifier: 'straight', text: '', coordinate: line[60], distance: 600, duration: 430, streetName },
        { type: 'destination', text: '', coordinate: line[120], distance: 0, duration: 0 },
      ],
      edgeSegments: edges.map(e => ({ startDistance: 0, endDistance: 0, ...e })),
    }])
  }

  test('stairs on the side of the turn', () => {
    const route = walk({ right: { streetName: undefined }, edges: [{ startDistance: 600, endDistance: 640, roadClass: 'steps' }] })
    expect(voiceText(step(route), t)).toBe('Take the stairs on your right')
  })

  test('a pedestrian bridge', () => {
    const route = walk({ right: { streetName: undefined }, edges: [{ startDistance: 600, endDistance: 700, roadClass: 'footway', roadEnvironment: 'bridge' }] })
    expect(voiceText(step(route), t)).toBe('Use the pedestrian bridge')
  })

  test('an ordinary crossing is at the crosswalk, light or not', () => {
    const route = ahead([{ startDistance: 0, endDistance: 600, roadClass: 'path' }, { startDistance: 600, endDistance: 615, roadClass: 'footway', crossing: 'traffic_signals' }])
    expect(voiceText(step(route), t)).toBe('Cross at the crosswalk')
    expect(voiceText(step(route), tEs)).toBe('Cruza por el paso de peatones')
  })

  test('a crossing names the road it crosses', () => {
    const crossing = (value: string) => ahead([{ startDistance: 600, endDistance: 615, roadClass: 'footway', crossing: value, crossingName: '7th Avenue' }])
    expect(voiceText(step(crossing('traffic_signals')), t)).toBe('Cross 7th Avenue at the crosswalk')
    expect(voiceText(step(crossing('marked')), tEs)).toBe('Cruza 7th Avenue por el paso de peatones')
    expect(voiceText(step(crossing('unmarked')), t)).toBe("Cross 7th Avenue carefully, there's no crosswalk")
  })

  test('a turn onto a street says nothing of crossing the one it leaves', () => {
    const route = walk({ edges: [{ startDistance: 612, endDistance: 625, roadClass: 'footway', crossing: 'marked' }] })
    expect(voiceText(step(route), t)).toBe('Turn right onto Trade Street')
    expect(bannerCue(step(route), t)).toBeNull()
  })

  test('turning at a light without crossing first is before it', () => {
    const route = walk({ edges: [{ startDistance: 612, endDistance: 625, roadClass: 'footway', crossing: 'traffic_signals' }] })
    expect(voiceText(step(route), t)).toBe('Turn right before the light onto Trade Street')
    expect(voiceText(step(route), tEs)).toBe('Gira a la derecha antes del semáforo hacia Trade Street')
    expect(bannerCue(step(route), t)).toBe('Before the light')
  })

  test('a light at the corner with no crosswalk on the way is before it', () => {
    expect(voiceText(step(walk({ hazards: [['traffic_signals', 598]] })), t)).toBe('Turn right before the light onto Trade Street')
  })

  test('a turn onto a path says which street it then crosses, and the banner keeps the turn', () => {
    const route = walk({ right: { streetName: undefined }, edges: [{ startDistance: 612, endDistance: 625, roadClass: 'footway', crossing: 'traffic_signals', crossingName: 'Church Street' }] })
    expect(voiceText(step(route), t)).toBe('Turn right, then cross Church Street')
    expect(bannerTitle(step(route), t)).toBe('Turn right')
    expect(bannerCue(step(route), t)).toBe('Cross Church Street')
  })

  /** North on Tryon, across Trade at the corner, then right onto Trade. */
  function acrossFirst(hazards: [RouteHazardKind, number][] = [], crossing = 'traffic_signals', way: Partial<RouteEdgeSegment> = {}) {
    const line = polyline([[0, 600], [0, 15], [90, 400]])
    return buildNavRoute([{
      mode: 'walking',
      geometry: line,
      instructions: [
        { type: 'start', text: '', coordinate: line[0], distance: 600, duration: 430, streetName: 'Tryon Street' },
        { type: 'continue', modifier: 'straight', text: '', coordinate: line[60], distance: 15, duration: 10 },
        { type: 'turn', modifier: 'right', text: '', coordinate: line[62], distance: 400, duration: 290, streetName: 'Trade Street' },
        { type: 'destination', text: '', coordinate: line.at(-1)!, distance: 0, duration: 0 },
      ],
      hazards: hazards.map(([kind, s]) => ({ kind, severity: 'low' as const, startDistance: s, coordinate: line[0] })),
      edgeSegments: [{ startDistance: 600, endDistance: 615, roadClass: 'footway', crossing, crossingName: 'Trade Street', ...way }],
    }])
  }

  test('crossing at the light first, then turning, is after it', () => {
    const route = acrossFirst([['traffic_signals', 605]])
    expect(voiceText(step(route), t)).toBe('Turn right after the light onto Trade Street')
    expect(voiceText(step(route), tEs)).toBe('Gira a la derecha después del semáforo hacia Trade Street')
    expect(bannerTitle(step(route), t)).toBe('Trade Street')
    expect(bannerCue(step(route), t)).toBe('After the light')
  })

  test('crossing the street turned onto first, then turning onto it', () => {
    const route = acrossFirst([], 'marked')
    expect(voiceText(step(route), t)).toBe('Cross Trade Street, then turn right onto it')
    expect(voiceText(step(route), tEs)).toBe('Cruza Trade Street y luego gira a la derecha por esa calle')
  })

  test('a signalled crossing with its own instructions keeps them', () => {
    const route = acrossFirst([], 'traffic_signals', { crossingIsland: true })
    expect(voiceText(step(route), t)).toBe('Cross Trade Street to the median, then wait for the next light, then turn right onto it')
    expect(step(route).anchor).toBeUndefined()
  })

  test('a turn onto a road through a signalled junction stays a turn', () => {
    const ride = city({ mode: 'cycling', edges: [{ startDistance: 600, endDistance: 1000, roadClass: 'tertiary', crossing: 'traffic_signals' }] })
    expect(voiceText(step(ride), t)).toBe('Turn right onto Trade Street')
  })

  test('entering a park', () => {
    const park = { startDistance: 600, endDistance: 1000, roadClass: 'path', inPark: true }
    const into = ahead([{ ...park, parkName: 'Freedom Park' }])
    expect(voiceText(step(into), t)).toBe('Enter Freedom Park and follow the path')
    const turn = walk({ right: { streetName: undefined }, edges: [park] })
    expect(voiceText(step(turn), t)).toBe('Turn right into the park')
    expect(voiceText(step(turn), tEs)).toBe('Gira a la derecha para entrar en el parque')
  })

  test('turning across a plaza, toward where it leads', () => {
    const plaza = { startDistance: 600, endDistance: 1000, roadClass: 'pedestrian', plaza: true }
    const named = walk({ right: { streetName: 'Foley Square' }, edges: [plaza] })
    expect(voiceText(step(named), t)).toBe('Turn right across Foley Square toward College Street')
    expect(voiceText(step(named), tEs)).toBe('Gira a la derecha y cruza Foley Square en dirección a College Street')
    expect(bannerTitle(step(named), t)).toBe('Foley Square')
    const unnamed = walk({ right: { streetName: undefined }, edges: [plaza] })
    expect(bannerTitle(step(unnamed), t)).toBe('Turn right across the plaza toward College Street')
  })

  test('a gentle turn into a plaza just crosses it', () => {
    const route = walk({ right: { type: 'continue', modifier: 'slight-right', streetName: undefined }, edges: [{ startDistance: 600, endDistance: 1000, roadClass: 'pedestrian', plaza: true }] })
    expect(voiceText(step(route), t)).toBe('Cross the plaza toward College Street')
  })

  test('a turn already inside a plaza does not cross it again', () => {
    const route = walk({ right: { streetName: undefined }, edges: [{ startDistance: 500, endDistance: 1000, roadClass: 'pedestrian', plaza: true }] })
    expect(step(route).plaza).toBeUndefined()
  })

  test('a turn already inside the park does not enter it again', () => {
    const route = walk({ right: { streetName: undefined }, edges: [{ startDistance: 500, endDistance: 1000, roadClass: 'path', inPark: true }] })
    expect(step(route).park).toBeUndefined()
  })

  test('stairs straight ahead', () => {
    const route = ahead([{ startDistance: 0, endDistance: 600, roadClass: 'path' }, { startDistance: 600, endDistance: 1200, roadClass: 'steps' }])
    expect(voiceText(step(route), t)).toBe('Take the stairs')
  })

  test('a sidewalk takes the name of the street it runs beside', () => {
    const sidewalk = { roadClass: 'footway', streetName: 'Trade Street', streetNameSource: 'geometry' as const }
    const turn = walk({ right: { streetName: undefined }, edges: [{ startDistance: 600, endDistance: 1000, ...sidewalk }] })
    expect(voiceText(step(turn), t)).toBe('Turn right onto Trade Street')
  })

  test('sets off along the street beside an unnamed sidewalk', () => {
    const route = buildNavRoute([{
      mode: 'walking',
      geometry,
      instructions: [
        { type: 'start', text: '', coordinate: geometry[0], distance: 600, duration: 430 },
        { type: 'destination', text: '', coordinate: geometry[60], distance: 0, duration: 0 },
      ],
      edgeSegments: [{ startDistance: 0, endDistance: 600, roadClass: 'footway', streetName: 'Tryon Street', streetNameSource: 'geometry' }],
    }])
    expect(voiceText(departure(route, route.steps[0]), t)).toBe('Head north along Tryon Street')
  })

  test('sets off across a plaza', () => {
    const route = ahead([{ startDistance: 0, endDistance: 600, roadClass: 'pedestrian', plaza: true }])
    expect(voiceText(departure(route, route.steps[0]), t)).toBe('Head north across the plaza')
    expect(voiceText(departure(route, route.steps[0]), tEs)).toBe('Ve hacia el norte cruzando la plaza')
  })

  test('sets off along the road toward the first street ahead', () => {
    const route = walk({})
    expect(voiceText(departure(route, route.steps[0]), t)).toBe('Head along Tryon Street toward Trade Street')
    expect(voiceText(departure(route, route.steps[0]), tEs)).toBe('Ve por Tryon Street en dirección a Trade Street')
    const crossed = walk({ edges: [{ startDistance: 300, endDistance: 315, roadClass: 'footway', crossing: 'marked', crossingName: '5th Street' }] })
    expect(voiceText(departure(crossed, crossed.steps[0]), t)).toBe('Head along Tryon Street toward 5th Street')
  })

  test('an unnamed path is named by where it leads', () => {
    const path = { startDistance: 600, endDistance: 1000, roadClass: 'path' }
    const turn = walk({ right: { streetName: undefined }, edges: [path] })
    expect(voiceText(step(turn), t)).toBe('Turn right onto the path toward College Street')
    const park = walk({ right: { streetName: undefined }, left: { streetName: undefined }, edges: [{ ...path, endDistance: 900 }, { startDistance: 900, endDistance: 1500, roadClass: 'path', inPark: true, parkName: 'Marshall Park' }] })
    expect(voiceText(step(park), t)).toBe('Turn right onto the path toward Marshall Park')
  })

  test('a fork in the park keeps toward where its branch leads', () => {
    const route = walk({
      right: { type: 'continue', modifier: 'slight-right', streetName: undefined },
      edges: [{ startDistance: 0, endDistance: 1500, roadClass: 'path', inPark: true, parkName: 'Freedom Park' }, { startDistance: 800, endDistance: 812, roadClass: 'footway', crossing: 'marked', crossingName: 'East Boulevard' }],
    })
    expect(voiceText(step(route), t)).toBe('At the fork, keep right toward East Boulevard')
  })

  test('a fork whose branch is a crosswalk is the crossing', () => {
    const route = walk({
      right: { type: 'continue', modifier: 'slight-right', streetName: undefined },
      edges: [{ startDistance: 600, endDistance: 612, roadClass: 'footway', crossing: 'marked', crossingName: 'Kings Drive' }],
    })
    expect(voiceText(step(route), t)).toBe('Cross Kings Drive at the crosswalk')
  })

  test('a fork onto a path tagged with a crossing it passes is a path', () => {
    const route = walk({
      right: { type: 'continue', modifier: 'slight-right', streetName: undefined },
      left: { streetName: undefined },
      edges: [{ startDistance: 600, endDistance: 1000, roadClass: 'footway', crossing: 'unmarked' }],
    })
    expect(voiceText(step(route), t)).toBe('At the fork, bear right onto the path')
  })
})

describe('crossing words', () => {
  const cross = (way: Omit<Extract<Action, { kind: 'crosswalk' }>, 'kind'>): RichInstruction => ({ action: { kind: 'crosswalk', ...way }, maneuver: 'straight' })

  test('the light only where it says which crossing', () => {
    expect(voiceText(cross({ signals: true, road: 'Franklin Avenue' }), t)).toBe('Cross Franklin Avenue at the crosswalk')
    expect(voiceText(cross({ signals: true, light: true, road: 'Franklin Avenue' }), t)).toBe('Cross Franklin Avenue at the light')
    expect(voiceText(cross({ signals: true, light: true, road: 'Madison Avenue', at: 'East 40th Street' }), t)).toBe('Cross Madison Avenue at the light at East 40th Street')
    expect(voiceText(cross({ signals: true, road: 'Madison Avenue', at: 'East 40th Street' }), tEs)).toBe('Cruza Madison Avenue a la altura de East 40th Street')
  })

  test('both streets of a diagonal corner', () => {
    expect(voiceText(cross({ signals: true, road: 'Bedford Avenue', then: 'Sterling Place' }), t)).toBe('Cross Bedford Avenue, then Sterling Place')
  })

  test('how to make the crossing', () => {
    expect(voiceText(cross({ signals: true, road: 'Flatbush Avenue', island: true }), t)).toBe('Cross Flatbush Avenue to the median, then wait for the next light')
    expect(voiceText(cross({ signals: false, road: 'Ocean Avenue', island: true }), t)).toBe('Cross Ocean Avenue using the island halfway')
    expect(voiceText(cross({ signals: true, road: 'Atlantic Avenue', button: true }), t)).toBe('Press the button to cross Atlantic Avenue')
    expect(voiceText(cross({ signals: true, diagonal: true }), t)).toBe('Cross diagonally when all traffic stops')
    expect(voiceText(cross({ signals: false, unmarked: true }), tEs)).toBe('Cruza con cuidado, no hay paso de peatones')
    const turn: RichInstruction = { action: { kind: 'turn', maneuver: 'left' }, maneuver: 'left', target: { kind: 'named', name: 'Clement Avenue' }, crossing: { signals: false, first: true, unmarked: true, road: 'Bay Street' } }
    expect(voiceText(turn, t)).toBe('Carefully cross Bay Street, then turn left onto Clement Avenue')
  })

  test('doubling back to the light names the corner', () => {
    const back: RichInstruction = {
      action: { kind: 'turn', maneuver: 'uturn' },
      maneuver: 'uturn',
      target: { kind: 'named', name: 'Sterling Place' },
      crossing: { signals: true, first: true, light: true, at: 'Rogers Avenue' },
    }
    expect(voiceText(back, t)).toBe('Cross at the light at Rogers Avenue, then head back along Sterling Place')
  })
})

describe('Spanish', () => {
  test('counts lights with masculine ordinals and lanes with their own', () => {
    const route = city({ hazards: [['traffic_signals', 420], ['traffic_signals', 596]] })
    const lanes = plan([['through'], false], [['through'], false], [['right'], true], [['right', 'through'], false])
    expect(voiceText(turnRight(route, { lanes }), tEs)).toBe('En el segundo semáforo, usa el segundo carril por la derecha para girar a la derecha hacia Trade Street')
  })
})

describe('stairs', () => {
  const stairs = (averageSlope: number, length = 40) =>
    city({ mode: 'walking', right: { streetName: undefined }, edges: [{ startDistance: 600, endDistance: 600 + length, roadClass: 'steps', averageSlope }] })
  const step = (route: NavRoute) => richInstruction(route, route.steps[1], { from: 560, speed: 1.4 })

  test('say which way they go, keeping the side', () => {
    expect(voiceText(step(stairs(10)), t)).toBe('Take the stairs up on your right')
    expect(voiceText(step(stairs(-25, 10)), t)).toBe('Take the stairs down on your right')
    expect(voiceText(step(stairs(10)), tEs)).toBe('Sube por las escaleras a tu derecha')
  })

  test('a rise too small for the elevation model to tell stays unsaid', () => {
    expect(voiceText(step(stairs(10, 5)), t)).toBe('Take the stairs on your right')
  })

  test('indoor levels outrank the grade', () => {
    const route = city({
      mode: 'walking',
      right: { streetName: undefined },
      edges: [
        { startDistance: 560, endDistance: 600, roadClass: 'footway', level: '1' },
        { startDistance: 600, endDistance: 615, roadClass: 'steps', averageSlope: 10 },
        { startDistance: 615, endDistance: 700, roadClass: 'footway', level: '0' },
      ],
    })
    expect(voiceText(step(route), t)).toBe('Take the stairs down to level 0')
  })
})

describe('passages', () => {
  const through = (edge: Partial<RouteEdgeSegment>, right: Step = { streetName: undefined }) =>
    city({ mode: 'walking', right, edges: [{ startDistance: 500, endDistance: 600, roadClass: 'footway' }, { startDistance: 600, endDistance: 700, roadClass: 'footway', ...edge }] })
  const step = (route: NavRoute) => richInstruction(route, route.steps[1], { from: 560, speed: 1.4 })

  test('a turn into a passage, an arcade or a building', () => {
    expect(voiceText(step(through({ passage: 'building' })), t)).toBe('Turn right into the passage')
    expect(voiceText(step(through({ passage: 'arcade' })), t)).toBe('Turn right into the arcade')
    expect(voiceText(step(through({ passage: 'indoor' })), t)).toBe('Turn right and go inside')
    expect(voiceText(step(through({ passage: 'indoor' })), tEs)).toBe('Gira a la derecha y entra en el edificio')
  })

  test('a footway tunnel is an underpass', () => {
    expect(voiceText(step(through({ roadEnvironment: 'tunnel' })), t)).toBe('Turn right into the underpass')
  })

  test('already inside, a turn is a turn', () => {
    const route = city({ mode: 'walking', right: { streetName: undefined }, edges: [{ startDistance: 500, endDistance: 700, roadClass: 'footway', passage: 'arcade' }] })
    expect(step(route).action.kind).toBe('turn')
  })

  test('setting off inside, there is nothing to go into', () => {
    const route = city({ mode: 'walking', edges: [{ startDistance: 0, endDistance: 100, roadClass: 'footway', passage: 'indoor' }] })
    expect(richInstruction(route, route.steps[0], { from: 0, speed: 1.4 }).action.kind).not.toBe('passage')
  })
})

describe('bike lanes', () => {
  const ride = (edges: Partial<RouteEdgeSegment>[]) => city({ mode: 'cycling', edges })
  const turnLeft = (route: NavRoute) => richInstruction(route, route.steps[2], { from: 960, speed: 5 })

  test('a bike lane on the far side of the road turned onto', () => {
    const route = ride([{ startDistance: 600, endDistance: 1000, roadClass: 'residential', cyclewaySide: 'left', cycleway: 'lane' }])
    expect(voiceText(turnRight(route), t)).toBe('Turn right onto Trade Street and use the bike lane on the left')
    expect(bannerCue(turnRight(route), t)).toBe('Bike lane on the left')
    expect(voiceText(turnRight(route), tEs)).toBe('Gira a la derecha hacia Trade Street y usa el carril bici de la izquierda')
  })

  test('says nothing of a lane on the near side, or one the rider is already in', () => {
    expect(turnRight(ride([{ startDistance: 600, endDistance: 1000, cyclewaySide: 'right' }])).bikeLane).toBeUndefined()
    expect(turnRight(ride([{ startDistance: 0, endDistance: 1000, cyclewaySide: 'left' }])).bikeLane).toBeUndefined()
  })

  test('a left turn off a protected lane on a major road is made in two stages', () => {
    const track = { startDistance: 600, endDistance: 1000, roadClass: 'secondary', cycleway: 'track', cyclewaySide: 'right' as const }
    expect(voiceText(turnLeft(ride([track])), t)).toBe('Go straight across, then turn left onto College Street')
    expect(bannerCue(turnLeft(ride([track])), t)).toBe('Two-stage turn')
    expect(voiceText(turnLeft(ride([track])), tEs)).toBe('Cruza recto y luego gira a la izquierda hacia College Street')
  })

  test('a painted lane, a side street or an unknown side is an ordinary turn', () => {
    const track = { startDistance: 600, endDistance: 1000, roadClass: 'secondary', cycleway: 'track', cyclewaySide: 'right' as const }
    expect(turnLeft(ride([{ ...track, cycleway: 'lane' }])).action.kind).toBe('turn')
    expect(turnLeft(ride([{ ...track, roadClass: 'residential' }])).action.kind).toBe('turn')
    expect(turnLeft(ride([{ ...track, cyclewaySide: undefined }])).action.kind).toBe('turn')
  })
})
