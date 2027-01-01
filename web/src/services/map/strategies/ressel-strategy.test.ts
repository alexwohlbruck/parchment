import { createPinia, setActivePinia } from 'pinia'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { mapHasTime, setMapTime } from '@/services/map/map-time.service'
import { ResselStrategy } from '@/services/map/strategies/ressel-strategy'
import type { ImagerySource } from '@/lib/imagery/imagery-stack'
import { poiBadgeName } from '@/lib/map-style/poi-badge'
import { mapEventBus } from '@/lib/event-bus'
import { useMapToolsStore } from '@/stores/map/map-tools.store'
import { MapProjection, MapTheme, ShadowMode, type MapEvents, type MapSettings } from '@/types/map.types'
import type { ResselCameraState, ResselHit, ResselMap, ResselModule, ResselOptions, ResselPosition, ScreenPoint } from '@/types/ressel.types'

const at = { lon: -80.84, lat: 35.22 }
const lngLat = { lng: at.lon, lat: at.lat }
const cafe: ResselHit = { kind: 'place', key: 'node/12', name: 'Café', at, osm: { type: 'node', id: '12' } }
const settings = {
  camera: { center: [at.lon, at.lat], zoom: 14, bearing: 0, pitch: 0 },
  theme: MapTheme.LIGHT,
  mapStyle: 'charlotte',
  projection: MapProjection.MERCATOR,
  shadows: ShadowMode.OFF,
} as unknown as MapSettings

function fakeEngine() {
  const listeners = new Map<string, (event: any) => void>()
  let state: ResselCameraState = { center: at, zoom: 14, bearing: 0, pitch: 0 }
  let options!: ResselOptions
  const marker = { at, set: vi.fn(), on: vi.fn(() => () => {}), remove: vi.fn() }
  const map = {
    camera: {
      get state() { return state },
      jump: vi.fn(to => { state = { ...state, ...to } }),
      ease: vi.fn(async () => true),
      fly: vi.fn(async () => true),
      show: vi.fn(async () => true),
      frame: vi.fn(() => ({ ...state, zoom: 12 })),
      setCovered: vi.fn(),
    },
    on: vi.fn((event, listener) => { listeners.set(event, listener); return () => {} }),
    setLook: vi.fn(async () => {}),
    setLanguage: vi.fn(),
    attach: vi.fn(() => marker),
    project: vi.fn((): ScreenPoint | undefined => undefined),
    unproject: vi.fn(() => undefined),
    visibleArea: vi.fn((): ResselPosition[] => []),
    hits: vi.fn((): ResselHit[] => []),
    setGestures: vi.fn(),
    destroy: vi.fn(),
  } satisfies ResselMap
  const module: ResselModule = {
    Ressel: {
      open: vi.fn(async (_canvas, given) => {
        options = given
        return map
      }),
    },
  }
  return {
    module,
    map,
    marker,
    options: () => options,
    fire: (event: string, data: unknown) => listeners.get(event)!(data),
    turn: (bearing: number, cause: string) => {
      listeners.get('camerastart')!({ camera: state, cause })
      state = { ...state, bearing }
      listeners.get('camera')!({ camera: state, cause })
      listeners.get('cameraend')!({ camera: state, cause })
    },
  }
}

const snapBearings = vi.fn((_center: { lng: number; lat: number }) => [0, 29])

const create = (module: ResselModule, onFailure = vi.fn(), extra: { settings?: Partial<MapSettings>; imagery?: ImagerySource[] } = {}) =>
  new ResselStrategy(document.createElement('div'), {
    module, settings: { ...settings, ...extra.settings }, imagery: extra.imagery ?? [], tileRoot: 'https://api.test/proxy/barrelman', language: 'de', snapBearings, onFailure,
  })

const stops: (() => void)[] = []
function heard<K extends keyof MapEvents>(event: K) {
  const listener = vi.fn()
  mapEventBus.on(event, listener)
  stops.push(() => mapEventBus.off(event, listener))
  return listener
}

beforeEach(() => {
  setActivePinia(createPinia())
  vi.useFakeTimers()
})

afterEach(() => {
  for (const stop of stops.splice(0)) stop()
  vi.useRealTimers()
  vi.unstubAllGlobals()
})

describe('ResselStrategy', () => {
  it('asks for tiles through the app server', async () => {
    const engine = fakeEngine()
    const fetched = vi.fn(async () => new Response())
    vi.stubGlobal('fetch', fetched)
    create(engine.module)

    const { signal } = new AbortController()
    await engine.options().fetch({ url: 'https://api.test/proxy/barrelman/detail/15/1/2', signal, priority: 'low' })

    expect(engine.options().tiles).toBe('https://api.test/proxy/barrelman')
    expect(fetched).toHaveBeenCalledWith(
      'https://api.test/proxy/barrelman/detail/15/1/2',
      { signal, priority: 'low', credentials: 'omit' },
    )
    expect(engine.options().language).toEqual(['de', 'local'])
    expect(engine.options().pins).toBe(false)
  })

  it('takes a page for a missing file', async () => {
    const engine = fakeEngine()
    vi.stubGlobal('fetch', async () => new Response('<html>', { headers: { 'content-type': 'text/html;charset=utf-8' } }))
    create(engine.module)
    const { signal } = new AbortController()
    const answer = await engine.options().fetch({ url: 'https://app.test/surface.webp', signal, priority: 'high' })
    expect(answer.status).toBe(404)
  })

  it('opens the place under a tap, and passes a bare tap on', async () => {
    const engine = fakeEngine()
    const clicked = heard('click')
    create(engine.module)
    await vi.advanceTimersByTimeAsync(0)
    const tap = { at, screen: { x: 5, y: 6 } }

    engine.fire('tap', { ...tap, hits: [{ kind: 'building', key: 'b', at }, cafe] })
    engine.fire('tap', { ...tap, hits: [] })

    expect(clicked.mock.calls.map(([event]) => event)).toEqual([
      { lngLat, point: { x: 5, y: 6 }, poi: { poiType: 'node', osmId: '12', name: 'Café' } },
      { lngLat, point: { x: 5, y: 6 } },
    ])
  })

  it('draws the layers services add, once, and shows and hides them', async () => {
    const engine = fakeEngine()
    const overlay = { set: vi.fn(), setLook: vi.fn(), get: vi.fn(), show: vi.fn(), remove: vi.fn() }
    const draw = vi.fn(() => overlay)
    Object.assign(engine.map, { overlay: draw })
    const ready = heard('overlays.ready')
    const strategy = create(engine.module)
    await vi.advanceTimersByTimeAsync(0)
    expect(ready).toHaveBeenCalledTimes(1)

    const layer = { visible: false, configuration: { id: 'route', type: 'line', source: 'trip', paint: { 'line-width': 6 } } } as any
    strategy.addLayer(layer)
    expect(draw).not.toHaveBeenCalled()

    strategy.addSource('trip', { type: 'geojson', data: { type: 'Feature', geometry: { type: 'LineString', coordinates: [[0, 0], [1, 1]] } } })
    strategy.addLayer(layer)
    strategy.addLayer(layer)
    expect(draw).toHaveBeenCalledTimes(1)
    expect(overlay.show).toHaveBeenLastCalledWith(false)
    strategy.toggleLayerVisibility('route', true)
    expect(overlay.show).toHaveBeenLastCalledWith(true)

    strategy.addLayer(layer, true)
    expect(overlay.remove).toHaveBeenCalledTimes(1)
    strategy.removeLayer('route')
    expect(strategy.mapInstance.getLayer('route')).toBeUndefined()
  })

  it('repaints a layer from a newer version of it', async () => {
    const engine = fakeEngine()
    const overlay = { set: vi.fn(), setLook: vi.fn(), get: vi.fn(), show: vi.fn(), remove: vi.fn() }
    Object.assign(engine.map, { overlay: vi.fn(() => overlay) })
    const strategy = create(engine.module)
    await vi.advanceTimersByTimeAsync(0)
    const names = (color: string, size: number) => ({ configuration: {
      id: 'names', type: 'symbol', source: 'places', layout: { 'text-field': ['get', 'name'], 'text-size': size }, paint: { 'text-color': color },
    } }) as any
    strategy.restyleLayer(names('#111111', 12))
    expect(overlay.setLook).not.toHaveBeenCalled()
    strategy.mapInstance.addSource('places', { type: 'geojson', data: { type: 'FeatureCollection', features: [] } })
    strategy.addLayer(names('#111111', 12))
    strategy.restyleLayer(names('#eeeeee', 14))
    expect(overlay.setLook).toHaveBeenLastCalledWith(expect.objectContaining({ text: expect.objectContaining({ color: '#eeeeee', size: 14 }) }))
  })

  it('tells a layer which of its features was tapped', async () => {
    const engine = fakeEngine()
    const overlay = { set: vi.fn(), setLook: vi.fn(), get: vi.fn(() => ({ properties: { id: 'bm1' } })), show: vi.fn(), remove: vi.fn() }
    Object.assign(engine.map, { overlay: vi.fn(() => overlay) })
    const map = create(engine.module).mapInstance
    await vi.advanceTimersByTimeAsync(0)
    map.addSource('places', { type: 'geojson', data: { type: 'FeatureCollection', features: [] } })
    map.addLayer({ id: 'dots', type: 'circle', source: 'places' })
    const tapped = vi.fn()
    map.on('click', 'dots', tapped)
    engine.fire('tap', { at, screen: { x: 1, y: 2 }, hits: [{ kind: 'overlay', key: '0', at, source: 'dots' }] })
    expect(overlay.get).toHaveBeenCalledWith('0')
    expect(tapped.mock.calls[0][0].features[0].properties).toEqual({ id: 'bm1' })
  })

  it('hands pictures over once the engine is up, and has missing ones drawn', async () => {
    vi.stubGlobal('ImageData', class { constructor(readonly data: Uint8ClampedArray, readonly width: number, readonly height: number) {} })
    const engine = fakeEngine()
    const addIcon = vi.fn(async (_name: string, _picture: ImageData, _options?: object) => {})
    Object.assign(engine.map, { addIcon })
    const map = create(engine.module).mapInstance
    const picture = (side: number) => ({ width: side, height: side, data: new Uint8ClampedArray(side * side * 4).fill(255) })
    map.addImage('plate', picture(4), { pixelRatio: 2, stretchX: [[1, 3]], stretchY: [[1, 2]] })
    expect(map.hasImage('plate')).toBe(true)
    expect(addIcon).not.toHaveBeenCalled()
    await vi.advanceTimersByTimeAsync(0)
    expect(addIcon).toHaveBeenCalledWith('plate', expect.objectContaining({ width: 4 }), { ratio: 2, stretch: [1, 1, 3, 2] })

    map.addImage('badge-lucide:star', picture(32), { pixelRatio: 1, sdf: true })
    expect(addIcon).toHaveBeenCalledTimes(1)
    const badge = poiBadgeName({ art: 'badge-lucide:star', plate: '#aa0000', ring: '#ffffff', ink: '#ffffff' } as any)
    engine.options().icon!(badge)
    expect(addIcon).toHaveBeenLastCalledWith(badge, expect.anything(), expect.anything())
    engine.options().icon!('somebody-elses')
    expect(addIcon).toHaveBeenCalledTimes(2)
  })

  it('draws Mapbox light expressions for the theme, and follows a change of theme', async () => {
    const engine = fakeEngine()
    const overlay = { set: vi.fn(), setLook: vi.fn(), get: vi.fn(), show: vi.fn(), remove: vi.fn() }
    const draw = vi.fn((_name: string, _look: any) => overlay)
    Object.assign(engine.map, { overlay: draw })
    const strategy = create(engine.module)
    await vi.advanceTimersByTimeAsync(0)
    strategy.addSource('places', { type: 'geojson', data: { type: 'FeatureCollection', features: [] } })
    strategy.addLayer({ configuration: { id: 'dots', type: 'circle', source: 'places', paint: {
      'circle-radius': 5,
      'circle-stroke-color': ['interpolate', ['linear'], ['measure-light', 'brightness'], 0.25, 'black', 0.3, 'white'],
    } } } as any)
    expect(draw.mock.calls[0][1].circles).toMatchObject({ radius: 5, edge: 'white' })

    strategy.mapInstance.setPaintProperty('dots', 'circle-radius', 9)
    const restyled = heard('restyle')
    strategy.setMapTheme(MapTheme.DARK)
    expect(overlay.setLook).toHaveBeenLastCalledWith(expect.objectContaining({ circles: { radius: 9, edge: 'black' } }))
    await vi.advanceTimersByTimeAsync(0)
    expect(restyled).toHaveBeenCalledTimes(1)
  })

  it('sends the switches made together as one complete look', async () => {
    const engine = fakeEngine()
    const strategy = create(engine.module)
    await vi.advanceTimersByTimeAsync(0)
    engine.map.setLook.mockClear()

    strategy.setPoiLabels(false)
    strategy.setRoadLabels(true)
    strategy.setMap3dObjects(false)
    strategy.setHillshade(false)
    strategy.setShadowMode(ShadowMode.OFF)
    strategy.setMap3dTerrain(false)
    strategy.setMapProjection(MapProjection.MERCATOR)
    await vi.advanceTimersByTimeAsync(0)

    expect(engine.map.setLook).toHaveBeenCalledTimes(1)
    expect(engine.map.setLook).toHaveBeenCalledWith(expect.objectContaining({
      theme: expect.any(String),
      dark: false,
      terrain: false,
      shape: 'flat',
      show: { trees: false, shading: false, shadows: false, names: expect.objectContaining({ food: false, roads: true }) },
    }))
  })

  it('hands the time over, and keeps the old light when asked', async () => {
    const engine = fakeEngine()
    const time = { set: vi.fn(async () => true) }
    Object.assign(engine.map, { time })
    const chosen = new Date('2026-06-21T18:00:00Z')
    setMapTime(chosen)
    stops.push(() => setMapTime(null))
    const strategy = create(engine.module)
    await vi.advanceTimersByTimeAsync(0)
    const last = () => (engine.map.setLook.mock.calls as any[]).at(-1)[0]
    expect(time.set.mock.calls).toEqual([[chosen]])
    expect(last()).toMatchObject({ light: 'time', seasons: false })
    expect(mapHasTime.value).toBe(true)

    setMapTime(null)
    expect(time.set).toHaveBeenLastCalledWith(null)
    strategy.setSunByTime(false)
    await vi.advanceTimersByTimeAsync(0)
    expect(last().light).toBeNull()

    strategy.destroy()
    expect(mapHasTime.value).toBe(false)
    setMapTime(chosen)
    expect(time.set).toHaveBeenCalledTimes(2)
  })

  it('opens with the old light, and tells an engine without a time nothing of it', async () => {
    const engine = fakeEngine()
    create(engine.module)
    await vi.advanceTimersByTimeAsync(0)
    expect(engine.map.setLook).toHaveBeenLastCalledWith(expect.not.objectContaining({ light: expect.anything() }))
    expect(mapHasTime.value).toBe(false)
    create(engine.module, undefined, { settings: { sunByTime: false } })
    expect(engine.options().look).toMatchObject({ light: null })
  })

  it('opens with the chosen photos, and follows the basemap and the stack', async () => {
    const photo = (id: string): ImagerySource => ({ id, kind: 'raster', source: { type: 'raster', tiles: [`https://${id}/{z}/{x}/{y}`] } })
    const engine = fakeEngine()
    const strategy = create(engine.module, undefined, { settings: { basemap: 'hybrid' }, imagery: [photo('a')] })
    expect(engine.options().look).toMatchObject({ basemap: 'hybrid', imagery: [{ tiles: ['https://a/{z}/{x}/{y}'] }] })
    await vi.advanceTimersByTimeAsync(0)
    const last = () => (engine.map.setLook.mock.calls as any[]).at(-1)[0]

    strategy.setSatelliteImagery([photo('b'), photo('a')])
    strategy.setBasemap('satellite')
    await vi.advanceTimersByTimeAsync(0)
    expect(last().basemap).toBe('satellite')
    expect(last().imagery).toHaveLength(2)

    strategy.setSatelliteImagery([{ id: 'mesh', kind: '3d-tiles', url: 'https://mesh' }])
    await vi.advanceTimersByTimeAsync(0)
    expect(last().basemap).toBe('standard')
  })

  it('gives a tap to the layer under it, and to the map when no layer takes it', async () => {
    const engine = fakeEngine()
    const click = heard('click')
    const strategy = create(engine.module)
    await vi.advanceTimersByTimeAsync(0)
    const saved = vi.fn(event => event.originalEvent.stopPropagation())
    strategy.mapInstance.on('click', 'saved', saved)
    const tap = (source: string) => engine.fire('tap', {
      at, screen: { x: 1, y: 2 }, hits: [{ kind: 'overlay', key: '7', at, source, properties: { id: '7' } }],
    })

    tap('saved')
    expect(saved.mock.calls[0][0].features).toMatchObject([{ properties: { id: '7' } }])
    expect(click).not.toHaveBeenCalled()
    tap('other')
    expect(click).toHaveBeenCalledTimes(1)
    strategy.mapInstance.off('click', 'saved', saved)
    tap('saved')
    expect(saved).toHaveBeenCalledTimes(1)
  })

  it('opens the street picture under a tap', async () => {
    const engine = fakeEngine()
    const [opened, click] = [heard('click:mapillary-image'), heard('click')]
    create(engine.module)
    await vi.advanceTimersByTimeAsync(0)
    const hit = { kind: 'overlay', key: '7', at, source: 'parchment', layer: 'mapillary-image', properties: { id: 7 } }

    engine.fire('tap', { at, screen: { x: 1, y: 2 }, hits: [hit] })
    expect(opened.mock.calls[0][0]).toMatchObject({ lngLat, image: { id: 7 } })
    expect(click).not.toHaveBeenCalled()

    useMapToolsStore().rawClickCapture = true
    engine.fire('tap', { at, screen: { x: 1, y: 2 }, hits: [hit] })
    expect(opened).toHaveBeenCalledTimes(1)
    expect(click).toHaveBeenCalledTimes(1)
  })

  it('asks again for the features of own layers a tap only names', async () => {
    const engine = fakeEngine()
    const opened = heard('click:mapillary-image')
    create(engine.module)
    await vi.advanceTimersByTimeAsync(0)
    engine.map.hits.mockReturnValue([{ kind: 'overlay', key: '7', at, source: 'parchment', layer: 'mapillary-image', properties: { id: 7 } }])

    engine.fire('tap', { at, screen: { x: 1, y: 2 }, pointer: 'touch', hits: [{ kind: 'overlay', key: '7', at, source: 'parchment/mapillary-image' }, cafe] })
    expect(engine.map.hits).toHaveBeenLastCalledWith({ x: 1, y: 2 }, { reach: 12 })
    expect(opened.mock.calls[0][0]).toMatchObject({ image: { id: 7 } })

    engine.map.project.mockReturnValue({ x: 30, y: 40 })
    engine.fire('tap', { at, screen: { x: 1, y: 2 }, pointer: 'touch', hits: [{ kind: 'overlay', key: '7', at, source: 'parchment/mapillary-image' }] })
    expect(engine.map.hits, 'where the map has moved it').toHaveBeenLastCalledWith({ x: 30, y: 40 }, { reach: 12 })
  })

  it('leaves the wait for a double tap to the engine', async () => {
    const engine = fakeEngine()
    const [clicked, opened] = [heard('click'), heard('click:mapillary-image')]
    const { mapInstance } = create(engine.module)
    await vi.advanceTimersByTimeAsync(0)
    expect(engine.options().gestures).not.toHaveProperty('tapWait')

    const finger = (type: string) => mapInstance.canvas.dispatchEvent(Object.assign(new Event(type, { bubbles: true }), {
      touches: type === 'touchend' ? [] : [{ clientX: 5, clientY: 6 }], pointerType: 'touch', pointerId: 1,
    }))
    finger('touchstart')
    finger('touchend')
    const tap = { at, screen: { x: 5, y: 6 }, pointer: 'touch' }
    engine.fire('tap', { ...tap, hits: [cafe] })
    engine.fire('tap', { ...tap, hits: [{ kind: 'overlay', key: '7', at, source: 'parchment', layer: 'mapillary-image', properties: { id: 7 } }] })
    expect(clicked).toHaveBeenCalledOnce()
    expect(opened).toHaveBeenCalledOnce()
  })

  it('answers what is drawn at a point or in a box', async () => {
    const engine = fakeEngine()
    const map = create(engine.module).mapInstance
    await vi.advanceTimersByTimeAsync(0)
    const mark = { kind: 'overlay', key: '1', at, source: 'parchment', layer: 'marks', properties: { id: 'a' } } as const
    engine.map.hits.mockReturnValue([cafe, mark])

    expect(map.queryRenderedFeatures([[8, 18], [12, 22]])).toMatchObject([{ layer: { id: 'marks' }, properties: { id: 'a' } }])
    expect(engine.map.hits).toHaveBeenLastCalledWith({ x: 10, y: 20 }, { reach: 2 })
    expect(map.queryRenderedFeatures([10, 20], { layers: ['others'] })).toEqual([])
    map.queryRenderedFeatures([[0, 0], [100, 80]])
    expect(engine.map.hits).toHaveBeenLastCalledWith({ from: { x: 0, y: 0 }, to: { x: 100, y: 80 } })
  })

  it('draws the bicycle network with the engine, and the comfort of streets as a layer', async () => {
    const engine = fakeEngine()
    const bicycles = { show: vi.fn(), hide: vi.fn() }
    const draw = vi.fn(() => ({ set: vi.fn(), setLook: vi.fn(), get: vi.fn(), show: vi.fn(), remove: vi.fn() }))
    Object.assign(engine.map, { bicycles, overlay: draw })
    const strategy = create(engine.module)
    await vi.advanceTimersByTimeAsync(0)
    const layer = (id: string, group: string, visible: boolean, origin = 'default') =>
      ({ groupId: `default:group:${group}`, origin, visible, configuration: { id, type: 'line', source: { id: 'cycling', type: 'geojson', data: null } } }) as any

    strategy.addLayer(layer('tracks', 'cycling:cycleways', true))
    strategy.addLayer(layer('tracks-casing', 'cycling:cycleways', true))
    strategy.addLayer(layer('routes', 'cycling:bike-routes', false))
    strategy.setBasemapGroup('cycling', true)
    await vi.advanceTimersByTimeAsync(0)
    expect(bicycles.show.mock.calls).toEqual([[{ parts: ['streets', 'cycleways'] }]])
    expect(draw).not.toHaveBeenCalled()

    strategy.setBasemapGroup('cycling', false)
    strategy.toggleLayerVisibility('tracks', false)
    strategy.toggleLayerVisibility('routes', true)
    await vi.advanceTimersByTimeAsync(0)
    expect(bicycles.show).toHaveBeenLastCalledWith({ parts: ['cycleways', 'routes'] })
    strategy.toggleLayerVisibility('tracks-casing', false)
    strategy.removeLayer('routes')
    await vi.advanceTimersByTimeAsync(0)
    expect(bicycles.hide).toHaveBeenCalledOnce()

    strategy.addLayer(layer('comfort', 'bike-suitability', true))
    strategy.addLayer(layer('mine', 'cycling:cycleways', true, 'user'))
    expect(draw).toHaveBeenCalledTimes(2)
  })

  it('tells the floor picker of the venue in view, and shows the floor picked', async () => {
    const engine = fakeEngine()
    const venue = { id: 7, name: '', floors: [{ floor: -1, name: 'B1' }, { floor: 0, name: 'G' }], opensOn: 0, buildings: ['way/12'] }
    let changed!: (state: object) => void
    const indoor = { state: { venue: null, floor: null } as object, show: vi.fn(), hide: vi.fn(), setFloor: vi.fn(), follow: vi.fn(), on: vi.fn((_: string, run) => { changed = run }) }
    Object.assign(engine.map, { indoor })
    const [focused, clicked] = [heard('indoor'), heard('click')]
    const strategy = create(engine.module)
    strategy.setIndoorMaps(true)
    await vi.advanceTimersByTimeAsync(0)
    expect(indoor.show).toHaveBeenCalledOnce()

    changed({ venue, floor: 0 })
    expect(focused.mock.calls[0][0]).toMatchObject({ venue: { id: 7, name: undefined, levels: [{ level: 0, name: 'G' }, { level: -1, name: 'B1' }] }, level: 0 })
    strategy.setIndoorLevel(null)
    expect(indoor.setFloor).toHaveBeenCalledWith(null)
    strategy.requestIndoorLevel({ key: 'step', level: -1 })
    strategy.requestIndoorLevel({ key: 'street', level: null })
    expect(indoor.follow.mock.calls).toEqual([[{ key: 'step', floor: -1 }], [null]])

    const tap = { at, screen: { x: 1, y: 2 }, hits: [{ kind: 'place', key: 'way/12', osm: { type: 'way', id: '12' }, at }] }
    indoor.state = { venue, floor: null }
    engine.fire('tap', tap)
    expect(clicked).not.toHaveBeenCalled()
    indoor.state = { venue, floor: 0 }
    engine.fire('tap', tap)
    expect(clicked).toHaveBeenCalledOnce()
  })

  it('switches gestures off and back on over those it opened with', async () => {
    const engine = fakeEngine()
    const map = create(engine.module).mapInstance
    map.dragPan.disable()
    await vi.advanceTimersByTimeAsync(0)
    map.doubleClickZoom.disable()
    expect(engine.map.setGestures).toHaveBeenLastCalledWith({ snapNorth: 0, snapBearings: expect.any(Function), pan: false, doubleTapZoom: false, doubleTapDrag: false })
    map.dragPan.enable()
    map.doubleClickZoom.enable()
    expect(engine.map.setGestures).toHaveBeenLastCalledWith({ snapNorth: 0, snapBearings: expect.any(Function) })
  })

  it('leaves places alone while a tool takes the raw click', async () => {
    const engine = fakeEngine()
    const clicked = heard('click')
    create(engine.module)
    await vi.advanceTimersByTimeAsync(0)
    useMapToolsStore().rawClickCapture = true

    engine.fire('tap', { at, screen: { x: 5, y: 6 }, hits: [cafe] })

    expect(clicked.mock.calls[0][0]).not.toHaveProperty('poi')
  })

  it('lets the engine ask where a turn may snap to', async () => {
    const engine = fakeEngine()
    create(engine.module)
    const { snapNorth, snapBearings: ask } = engine.options().gestures!
    expect(snapNorth).toBe(0)
    expect(ask!(at)).toEqual([0, 29])
    expect(snapBearings).toHaveBeenLastCalledWith(lngLat)
  })

  it('reports the end of a turn only when a person made it', async () => {
    const engine = fakeEngine()
    const rotated = heard('rotateend')
    const ended = heard('moveend')
    create(engine.module)
    await vi.advanceTimersByTimeAsync(0)

    engine.turn(10, 'animation')
    expect(ended).toHaveBeenCalledOnce()
    expect(rotated).not.toHaveBeenCalled()

    engine.turn(20, 'person')
    expect(ended).toHaveBeenCalledTimes(2)
    expect(rotated).toHaveBeenCalledOnce()
  })

  it('hands the engine markers placed before and after it starts, and takes them back', async () => {
    const engine = fakeEngine()
    const strategy = create(engine.module)
    strategy.addMarker('early', lngLat)
    await vi.advanceTimersByTimeAsync(0)
    strategy.addMarker('late', lngLat)
    expect(engine.map.attach).toHaveBeenCalledTimes(2)

    strategy.setMarkerLngLat('early', { lng: 1, lat: 2 })
    expect(engine.marker.set).toHaveBeenCalledWith({ at: { lon: 1, lat: 2 } })

    strategy.destroy()
    expect(engine.marker.remove).toHaveBeenCalledTimes(2)
    expect(engine.map.destroy).toHaveBeenCalledOnce()
  })

  it('keeps a camera move and a look change made while the engine loads', async () => {
    const engine = fakeEngine()
    const strategy = create(engine.module)
    strategy.jumpTo({ zoom: 9 })
    strategy.setMapTheme(MapTheme.DARK)
    await vi.advanceTimersByTimeAsync(0)

    expect(engine.map.camera.jump).toHaveBeenCalledWith(expect.objectContaining({ zoom: 9 }))
    expect(engine.map.setLook).toHaveBeenLastCalledWith(expect.objectContaining({ dark: true }))
  })

  it('moves by pixels from where the centre is drawn', async () => {
    const engine = fakeEngine()
    const { mapInstance: map } = create(engine.module)
    await vi.advanceTimersByTimeAsync(0)
    engine.map.project.mockReturnValue({ x: 300, y: 200 } as any)
    engine.map.unproject.mockReturnValue({ lon: 1, lat: 2 } as any)
    map.panBy([10, -20], { duration: 0 })
    expect(engine.map.unproject).toHaveBeenLastCalledWith({ x: 310, y: 180 })
    expect(engine.map.camera.jump).toHaveBeenLastCalledWith(expect.objectContaining({ center: { lon: 1, lat: 2 } }))

    engine.map.unproject.mockReturnValue(undefined)
    map.panBy([10, 0])
    expect(engine.map.camera.jump).toHaveBeenCalledTimes(1)
  })

  it('says so when the engine cannot start, unless the map is already gone', async () => {
    vi.spyOn(console, 'error').mockImplementation(() => {})
    const broken: ResselModule = { Ressel: { open: () => Promise.reject(new Error('no WebGL2')) } }
    const onFailure = vi.fn()
    create(broken, onFailure)
    create(broken, onFailure).destroy()
    await vi.advanceTimersByTimeAsync(0)

    expect(onFailure).toHaveBeenCalledOnce()
  })

  it('gives up when the graphics card is lost for good, not on a failed tile', async () => {
    vi.spyOn(console, 'error').mockImplementation(() => {})
    const engine = fakeEngine()
    const onFailure = vi.fn()
    create(engine.module, onFailure)
    await vi.advanceTimersByTimeAsync(0)

    engine.fire('error', { error: new Error('refused'), source: 'tiles' })
    expect(onFailure).not.toHaveBeenCalled()
    engine.fire('error', { error: new Error('lost'), source: 'graphics' })
    expect(onFailure).toHaveBeenCalledOnce()
  })

  it('frames an area beside panels, and leaves the covered part as it was', async () => {
    const engine = fakeEngine()
    const strategy = create(engine.module)
    await vi.advanceTimersByTimeAsync(0)
    strategy.mapInstance.setPadding({ left: 100 })
    const { camera } = engine.map

    strategy.fitBounds({ minLng: 1, minLat: 2, maxLng: 3, maxLat: 4 }, { padding: { left: 200, bottom: 50 } })

    expect(camera.frame).toHaveBeenCalledWith(
      { west: 1, south: 2, east: 3, north: 4 },
      { bearing: 0, pitch: 0, maxZoom: undefined, margin: 0 },
    )
    expect(camera.setCovered.mock.calls.slice(-2)).toEqual([
      [{ top: 0, right: 0, bottom: 50, left: 300 }, { move: false }],
      [{ top: 0, right: 0, bottom: 0, left: 100 }, { move: false }],
    ])
    // The panel is on the left, so the camera looks left of the area's middle.
    const [to] = camera.fly.mock.calls[0] as unknown as [ResselCameraState]
    expect(to.zoom).toBe(12)
    expect(to.center.lon).toBeLessThan(at.lon)
    expect(to.center.lat).toBeLessThan(at.lat)
  })

  it('reads bounds across the date line as one stretch', async () => {
    const engine = fakeEngine()
    const strategy = create(engine.module)
    await vi.advanceTimersByTimeAsync(0)
    engine.map.camera.jump({ center: { lon: 179, lat: 0 } })
    engine.map.visibleArea.mockReturnValue([{ lon: 177, lat: -1 }, { lon: -179, lat: 1 }])

    expect(strategy.mapInstance.getBounds()!.toArray()).toEqual([[177, -1], [181, 1]])
  })

  it('reports a gesture as a drag, and a camera jump with what came with it', async () => {
    const engine = fakeEngine()
    const map = create(engine.module).mapInstance
    await vi.advanceTimersByTimeAsync(0)
    const heardOf: [string, unknown][] = []
    for (const type of ['dragstart', 'moveend', 'dragend']) map.on(type, (event: unknown) => heardOf.push([type, event]))

    map.jumpTo({ zoom: 15 }, { followFrame: true })
    engine.turn(0, 'app')
    engine.turn(10, 'person')

    expect(heardOf).toEqual([
      ['moveend', { followFrame: true }],
      ['dragstart', { originalEvent: true }],
      ['moveend', { originalEvent: true }],
      ['dragend', { originalEvent: true }],
    ])
  })

  it('tells of a turn of the wheel at once, before a following camera can end it', async () => {
    const map = create(fakeEngine().module).mapInstance
    const heardOf: string[] = []
    for (const type of ['dragstart', 'dragend']) map.on(type, () => heardOf.push(type))

    map.getCanvas().dispatchEvent(new WheelEvent('wheel', { deltaX: 40 }))
    expect(heardOf).toEqual([])
    map.getCanvas().dispatchEvent(new WheelEvent('wheel', { deltaY: 40 }))
    expect(heardOf).toEqual(['dragstart', 'dragend'])
  })

  it('hides places and stations while navigating, and shows them after', async () => {
    const engine = fakeEngine()
    const strategy = create(engine.module)
    await vi.advanceTimersByTimeAsync(0)
    const names = () => (engine.map.setLook.mock.lastCall as any)[0].show?.names ?? {}

    expect(strategy.muteForGuidance(true)).toBe(true)
    await vi.advanceTimersByTimeAsync(0)
    expect(Object.values(names())).toContain(false)
    strategy.muteForGuidance(false)
    await vi.advanceTimersByTimeAsync(0)
    expect(Object.values(names())).not.toContain(false)
  })
})
