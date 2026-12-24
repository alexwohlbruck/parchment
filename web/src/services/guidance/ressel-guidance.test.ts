import { describe, expect, it, vi } from 'vitest'
import { buildNavRoute } from '@/lib/guidance/nav-route'
import { ResselGuidanceRoute, ResselGuidanceVehicle, resselRoute } from '@/services/guidance/ressel-guidance'
import type { ResselMapFacade } from '@/services/map/strategies/ressel-map-facade'

const at = (lng: number) => ({ lng, lat: 35.2 })
const route = () => buildNavRoute([
  {
    mode: 'driving',
    geometry: [at(-80.84), at(-80.839), at(-80.838)],
    edgeSegments: [
      { startDistance: 0, endDistance: 90 },
      { startDistance: 90, endDistance: 180, roadEnvironment: 'bridge' },
    ] as any,
  },
])!

function fakeMap(up = true) {
  const line = { progress: 0, set: vi.fn(), remove: vi.fn() }
  const vehicle = { pose: undefined as any, set: vi.fn(), remove: vi.fn() }
  const engine = {
    route: vi.fn((_options: unknown) => line),
    addVehicleModel: vi.fn(),
    vehicle: vi.fn((_options: unknown) => vehicle),
    attach: vi.fn(() => ({ set: vi.fn(), on: vi.fn(), remove: vi.fn() })),
  }
  const waiting: ((engine: any) => void)[] = []
  const map = {
    whenUp: (run: (engine: any) => void) => (up ? run(engine) : waiting.push(run)),
    on: vi.fn(),
    off: vi.fn(),
    project: () => ({ x: 0, y: 0 }),
    add: vi.fn(),
    drop: vi.fn(),
  } as unknown as ResselMapFacade
  return { map, engine, line, vehicle, start: () => waiting.splice(0).forEach(run => run(engine)) }
}

describe('Ressel navigation', () => {
  it('describes a route by its own metres, colours and bridges', () => {
    const options = resselRoute(route())
    expect(options.path[0]).toEqual([-80.84, 35.2])
    expect(options.along).toHaveLength(options.path.length)
    expect(options.legs).toHaveLength(1)
    expect(options.legs[0].color).toMatch(/^#[0-9a-f]{6}$/i)
    expect(options.legs[0].casing).toMatch(/^#[0-9a-f]{6}$/i)
    expect(options.levels).toEqual([{ from: 90, until: 180, on: 'bridge' }])
  })

  it('gives each leg its heights from where the leg starts, and leaves a leg nobody looked up alone', () => {
    const leg = (from: number, to: number, structures?: unknown) =>
      ({ mode: 'driving', geometry: [at(from), at(to)], ...(structures !== undefined && { structures }) }) as any
    const bridge = { startDistance: 20, endDistance: 60, kind: 'bridge', ways: [7], profile: [[20, 200, 0], [60, null, 8]] }
    const nav = buildNavRoute([leg(-80.84, -80.839), leg(-80.839, -80.838, [bridge]), leg(-80.838, -80.837, [])])!
    const [first, second, third] = nav.segments
    const { levels, structures } = resselRoute(nav)
    const start = second.startDistance
    expect(start).toBe(first.endDistance)
    expect(structures).toEqual([{ ...bridge, startDistance: start + 20, endDistance: start + 60, profile: [[start + 20, 200, 0], [start + 60, null, 8]] }])
    expect(levels).toEqual([
      { from: start, until: start + 20, on: 'ground' },
      { from: start + 20, until: start + 60, on: 'bridge' },
      { from: start + 60, until: second.endDistance, on: 'ground' },
      { from: third.startDistance, until: third.endDistance, on: 'ground' },
    ])
  })

  it('never takes "not looked up" for "on the ground", nor the other way round', () => {
    const legs = (extra: object) => resselRoute(buildNavRoute([{ mode: 'driving', geometry: [at(-80.84), at(-80.839)], ...extra }])!)
    expect(legs({})).not.toHaveProperty('structures')
    expect(legs({}).levels).toEqual([])
    expect(legs({ structures: [] }).structures).toEqual([])
    expect(legs({ structures: [] }).levels).toMatchObject([{ from: 0, on: 'ground' }])
  })

  it('catches up once the engine is up', () => {
    const { map, engine, line, start } = fakeMap(false)
    const drawn = new ResselGuidanceRoute(map, route())
    drawn.update(40, null, [])
    expect(engine.route).not.toHaveBeenCalled()
    start()
    expect(line.progress).toBe(40)
  })

  it('draws nothing for a trip that ended while the engine started', () => {
    const { map, engine, start } = fakeMap(false)
    new ResselGuidanceRoute(map, route()).destroy()
    start()
    expect(engine.route).not.toHaveBeenCalled()
  })

  it('starts a new route from its beginning', () => {
    const { map, line } = fakeMap()
    const drawn = new ResselGuidanceRoute(map, route())
    drawn.update(40, null, [])
    drawn.setRoute(route())
    expect(line.set).toHaveBeenCalled()
    expect(line.progress).toBe(0)
    drawn.destroy()
    expect(line.remove).toHaveBeenCalled()
  })

  it('stands the vehicle on the route while it is on it', () => {
    const { map, engine, line, vehicle } = fakeMap()
    const drawn = new ResselGuidanceVehicle(map, () => line as any)
    drawn.show('suv', '#ff0000')
    drawn.show('suv', '#00ff00')
    expect(engine.addVehicleModel).toHaveBeenCalledTimes(1)
    expect(vehicle.set).toHaveBeenCalledWith({ model: 'suv', color: '#00ff00' })
    drawn.move({ ...at(-80.84), bearing: 90, along: 12 })
    expect(vehicle.pose).toEqual({ at: { lon: -80.84, lat: 35.2 }, heading: 90, route: line, along: 12 })
    drawn.move({ ...at(-80.84), bearing: 90 })
    expect(vehicle.pose).toEqual({ at: { lon: -80.84, lat: 35.2 }, heading: 90 })
    drawn.show(null, '')
    expect(vehicle.remove).toHaveBeenCalled()
  })

  it('places a vehicle that stood still while the engine started', () => {
    const { map, vehicle, start } = fakeMap(false)
    const drawn = new ResselGuidanceVehicle(map, () => null)
    drawn.show('suv', '#ff0000')
    drawn.move({ ...at(-80.84), bearing: 10, along: 5 })
    start()
    expect(vehicle.pose).toEqual({ at: { lon: -80.84, lat: 35.2 }, heading: 10 })
  })
})
