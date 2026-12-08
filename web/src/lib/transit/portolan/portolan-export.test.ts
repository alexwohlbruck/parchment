import { describe, expect, test } from 'vitest'
import { buildMapStyle } from '@/lib/map-style/build'
import { modeExprs } from './expressions'
import { feedRibbonLayers } from './ribbon-layers'
import { symbolLayers } from './symbol-layers'
import { PLACEHOLDERS, fillPlaceholders, portolanLayersFile, portolanTheme } from './portolan-export'

const ferry = { color: '#123456', width: ['interpolate', ['linear'], ['zoom'], 10, 1, 14, 2], dasharray: [3, 1], opacity: 0.5 }
const styles = [
  null,
  { modes: { metro: { width: 1.4, opacity: 1 }, bus: { width: 0.6, opacity: 0.7 } } },
  { modes: { tram: { width: 0.9, opacity: 0.8 }, ferry: { width: 2, opacity: 1 } } },
]

describe('portolanLayersFile', () => {
  const file = portolanLayersFile({})

  test.each(['_local', 'f-dr5r-nyctsubway', 'f-9q9-bart'])('fills into %s\'s own ribbon layers', feed => {
    for (const style of styles) {
      const { w, o } = modeExprs(style as any)
      const values = {
        [PLACEHOLDERS.feed]: feed,
        [PLACEHOLDERS.width]: w,
        [PLACEHOLDERS.opacity]: o,
        [PLACEHOLDERS.ferryColor]: ferry.color,
        [PLACEHOLDERS.ferryWidth]: ferry.width,
        [PLACEHOLDERS.ferryDasharray]: ferry.dasharray,
        [PLACEHOLDERS.ferryOpacity]: ferry.opacity,
      }
      expect(fillPlaceholders(file.ribbons, values)).toEqual(feedRibbonLayers(feed, { w, o }, true, ferry))
    }
  })

  test('fills into the station and line bullet layers for a basemap\'s lettering', () => {
    const labelPaint = { 'text-color': '#e9ebf2', 'text-halo-color': 'rgba(13,16,22,0.9)', 'text-halo-width': 1.6 }
    const filled = fillPlaceholders(file.symbols, {
      [PLACEHOLDERS.labelFont]: ['Geist Bold'],
      [PLACEHOLDERS.labelColor]: labelPaint['text-color'],
      [PLACEHOLDERS.labelHalo]: labelPaint['text-halo-color'],
      [PLACEHOLDERS.labelHaloWidth]: labelPaint['text-halo-width'],
    })
    expect(filled).toEqual(
      symbolLayers({ source: 'portolan-stations', mapbox: false, anchorOffsets: true, labelFont: ['Geist Bold'], labelPaint }),
    )
  })

  test('samples the hour filter across the week, Monday first', () => {
    expect(file.actsSamples).toHaveLength(8)
    const monday3am = file.actsSamples.find(s => s.day === 0 && s.hour === 3)!
    // hour 3: digit 0*6 + 5, bit 3
    expect(JSON.stringify(monday3am.filter)).toContain('["slice",["coalesce",["get","acts"],""],5,6]')
  })
})

describe('portolanTheme', () => {
  for (const theme of ['light', 'dark'] as const) {
    test(`letters and places the network over the ${theme} basemap`, () => {
      const layers = buildMapStyle({ tileServerUrl: 'https://tiles.invalid', theme }).layers as any[]
      const t = portolanTheme(layers)
      expect(t.labelColor).toBe(theme === 'dark' ? '#e9ebf2' : '#283043')
      expect(layers.some(l => l.id === t.labelsBefore && l.type === 'symbol')).toBe(true)
    })
  }
})
