import { describe, expect, it } from 'vitest'
import type { CanvasDataLayer } from '@/types/canvas.types'
import { classLabels, dataLegend, formatClassValue, visibleDataLayers } from './legend'
import { CATEGORY_PALETTE, OTHER_COLOR } from './color-ramps'

function layer(overrides: Partial<CanvasDataLayer>): CanvasDataLayer {
  return {
    id: 'l',
    kind: 'data',
    name: 'Layer',
    visible: true,
    render: 'shapes',
    data: { type: 'FeatureCollection', features: [] },
    ...overrides,
  }
}

describe('formatClassValue', () => {
  it('compacts big numbers and keeps small ones readable', () => {
    expect(formatClassValue(1_234_567, 'en-US')).toBe('1.23M')
    expect(formatClassValue(42_000, 'en-US')).toBe('42K')
    expect(formatClassValue(1234.56, 'en-US')).toBe('1,234.6')
    expect(formatClassValue(0.04567, 'en-US')).toBe('0.0457')
  })
})

describe('classLabels', () => {
  it('labels each class by its range, and a one-value class by its value', () => {
    expect(classLabels([0, 10, 1000, 1000], 'en-US')).toEqual(['0 – 10', '10 – 1,000', '1,000'])
  })
})

describe('dataLegend', () => {
  it('shows one swatch for a single colour', () => {
    expect(dataLegend(layer({ style: { color: '#ff0000' } }), '#000')).toEqual({ kind: 'simple', color: '#ff0000' })
  })

  it('adds Other only when the data has values past the list', () => {
    const legend = (hasOther: boolean) =>
      dataLegend(
        layer({
          style: {
            colorBy: {
              kind: 'category',
              property: 'k',
              palette: 'default',
              categories: [{ value: 'a', color: CATEGORY_PALETTE[0] }],
              otherColor: OTHER_COLOR,
              hasOther,
            },
          },
        }),
        '#000',
      )
    expect(legend(false)).toMatchObject({ kind: 'category', other: null })
    expect(legend(true)).toMatchObject({ other: OTHER_COLOR })
  })

  it('pairs each class colour with its range', () => {
    const legend = dataLegend(
      layer({
        style: {
          colorBy: { kind: 'value', property: 'pop', ramp: 'blues', method: 'quantile', breaks: [0, 5, 10], colors: ['#a', '#b'] },
        },
      }),
      '#000',
      undefined,
      'en-US',
    )
    expect(legend).toEqual({
      kind: 'value',
      property: 'pop',
      items: [
        { color: '#a', label: '0 – 5' },
        { color: '#b', label: '5 – 10' },
      ],
    })
  })
})

describe('visibleDataLayers', () => {
  it('lists shown data layers topmost first, skipping hidden groups', () => {
    const a = layer({ id: 'a' })
    const b = layer({ id: 'b' })
    const hidden = layer({ id: 'c', visible: false })
    const grouped = layer({ id: 'd' })
    const ids = visibleDataLayers({
      layers: [a, b, hidden, grouped],
      groups: [{ id: 'g', name: 'G', visible: false, children: ['d'] }],
      order: ['a', 'b', 'c', 'g'],
    }).map(l => l.id)
    expect(ids).toEqual(['b', 'a'])
  })
})
