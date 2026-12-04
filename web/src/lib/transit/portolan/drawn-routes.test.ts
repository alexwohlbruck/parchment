import { describe, expect, test } from 'vitest'
import { drawableRoutes, drawnHex, drawnLines, drawnRoutesSignature, drawnStationFeatures } from './drawn-routes'
import type { PortolanDrawnRoute } from './portolan-transit.types'

const stop = (name: string, lng: number, bullets: PortolanDrawnRoute['stops'][number]['bullets'] = []) => ({ name, lng, lat: 40.7, bullets })
const route = (over: Partial<PortolanDrawnRoute> = {}): PortolanDrawnRoute => ({
  color: '#ff6600',
  coordinates: [[-74, 40.7], [-73.9, 40.7]],
  stops: [stop('First', -74), stop('Middle', -73.95), stop('Last', -73.9)],
  ...over,
})

describe('drawnHex', () => {
  test('normalises a colour to bare upper-case hex', () => {
    expect(drawnHex('#ff6600')).toBe('FF6600')
    expect(drawnHex('ab12cd')).toBe('AB12CD')
  })

  test('falls back to the default line colour for anything else', () => {
    expect(drawnHex(null)).toBe('007CBF')
    expect(drawnHex('red')).toBe('007CBF')
  })
})

describe('drawableRoutes', () => {
  test('drops routes with neither stops nor a line', () => {
    const empty = route({ stops: [], coordinates: [[-74, 40.7]] })
    const stopsOnly = route({ coordinates: null })
    expect(drawableRoutes([empty, stopsOnly])).toEqual([stopsOnly])
    expect(drawableRoutes(null)).toEqual([])
  })
})

describe('drawnRoutesSignature', () => {
  test('changes when a stop\'s bullets do, and not otherwise', () => {
    const before = drawnRoutesSignature([route()])
    expect(drawnRoutesSignature([route()])).toBe(before)
    const relabelled = route({ stops: [stop('First', -74, [{ label: 'X' }])] })
    expect(drawnRoutesSignature([relabelled])).not.toBe(before)
  })
})

describe('drawnLines', () => {
  test('draws only routes that bring their own line, in their colour', () => {
    expect(drawnLines([route(), route({ coordinates: null })])).toEqual([
      { coordinates: [[-74, 40.7], [-73.9, 40.7]], color: '#FF6600' },
    ])
    expect(drawnLines(null)).toEqual([])
  })
})

describe('drawnStationFeatures', () => {
  const rows = (name: string) => name.length

  test('gives each stop a dot in the line colour and a labelled station', () => {
    const [dot, station] = drawnStationFeatures([route()], rows)
    expect(dot.properties).toEqual({ ftype: 'marker', icon: 'dots-FF6600@0', bearing: 0, nmarkers: 1 })
    expect(station.properties).toEqual({ ftype: 'station', name: 'First', nmarkers: 1, rank: 0, imp: 1, nrows: 5 })
    expect(station.geometry).toEqual({ type: 'Point', coordinates: [-74, 40.7] })
  })

  test('ranks the two ends above the stops between them', () => {
    const stations = drawnStationFeatures([route()], rows).filter(f => f.properties.ftype === 'station')
    expect(stations.map(f => f.properties.imp)).toEqual([1, 0, 1])
  })

  test('builds a bullet strip from distinct short labels', () => {
    const bullets = [{ label: 'X', color: '#123456' }, { label: 'X', color: '#123456' }, { label: 'Y', shape: 'diamond' }, { label: 'Orange Line' }, { label: '' }]
    const [, station] = drawnStationFeatures([route({ stops: [stop('Hub', -74, bullets)] })], rows)
    expect(station.properties.brow).toBe('row-blt-123456--X|blt-007CBF-diamond-Y')
  })

  test('draws nothing without routes', () => {
    expect(drawnStationFeatures(null, rows)).toEqual([])
  })
})
