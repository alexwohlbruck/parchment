import { describe, it, expect } from 'vitest'
import {
  canvasLayerForMapLayer,
  formatPropertyValue,
  inspectFeature,
  propertyLabel,
} from './feature-inspection'

describe('inspectFeature', () => {
  it('takes the name as the title and leaves it out of the rows', () => {
    const result = inspectFeature({ name: 'Dolores Park', acres: 15.9 })
    expect(result.title).toBe('Dolores Park')
    expect(result.rows.map(row => row.key)).toEqual(['acres'])
  })

  it('hides ids, styling and the exported mark record', () => {
    const result = inspectFeature({
      id: 4,
      OBJECTID: 12,
      _internal: 'x',
      stroke: '#f00',
      'fill-opacity': 0.4,
      parchment: { tool: 'pin' },
      kind: 'park',
    })
    expect(result.rows.map(row => row.key)).toEqual(['kind'])
  })

  it('skips empty values rather than showing blank rows', () => {
    const result = inspectFeature({ note: '', owner: null, kind: 'park' })
    expect(result.rows.map(row => row.key)).toEqual(['kind'])
  })

  it('has no title when nothing names the feature', () => {
    expect(inspectFeature({ kind: 'park' }).title).toBeNull()
  })
})

describe('formatPropertyValue', () => {
  it('groups quantities but not years or codes', () => {
    expect(formatPropertyValue('population', 1234567, 'en-US')?.text).toBe('1,234,567')
    expect(formatPropertyValue('year_built', 1998, 'en-US')?.text).toBe('1998')
    expect(formatPropertyValue('zip', 94110, 'en-US')?.text).toBe('94110')
    expect(formatPropertyValue('opened', 1867, 'en-US')?.text).toBe('1867')
  })

  it('rounds long decimals', () => {
    expect(formatPropertyValue('ratio', 3.14159, 'en-US')?.text).toBe('3.14')
  })

  it('turns web addresses and emails into links', () => {
    expect(formatPropertyValue('website', 'https://www.example.com/parks/')).toEqual({
      kind: 'link',
      text: 'example.com/parks',
      href: 'https://www.example.com/parks/',
    })
    expect(formatPropertyValue('contact', 'hi@example.com')).toMatchObject({
      kind: 'link',
      href: 'mailto:hi@example.com',
    })
  })

  it('reads booleans and lists as words', () => {
    expect(formatPropertyValue('open', true)?.text).toBe('Yes')
    expect(formatPropertyValue('tags', ['a', 'b'])?.text).toBe('a, b')
    expect(formatPropertyValue('tags', '["a","b"]')?.text).toBe('a, b')
  })

  it('drops nested objects, which have no single-line reading', () => {
    expect(formatPropertyValue('meta', { a: 1 })).toBeNull()
    expect(formatPropertyValue('meta', '{"a":1}')).toBeNull()
  })
})

describe('propertyLabel', () => {
  it('reads snake, kebab and camel case as words', () => {
    expect(propertyLabel('opening_hours')).toBe('Opening hours')
    expect(propertyLabel('populationDensity')).toBe('Population density')
    expect(propertyLabel('addr:street')).toBe('Addr street')
  })
})

describe('canvasLayerForMapLayer', () => {
  const layers = [{ id: 'cl-ab' }, { id: 'cl-abc' }]
  const prefix = 'canvas-editor-c1-'

  it('finds the layer behind a suffixed map layer', () => {
    expect(canvasLayerForMapLayer('canvas-editor-c1-cl-abc-points', prefix, layers)?.id).toBe('cl-abc')
    expect(canvasLayerForMapLayer('canvas-editor-c1-cl-ab', prefix, layers)?.id).toBe('cl-ab')
  })

  it('ignores another canvas or renderer', () => {
    expect(canvasLayerForMapLayer('canvas-main-c1-cl-abc', prefix, layers)).toBeNull()
    expect(canvasLayerForMapLayer('canvas-editor-c1-annotations:an-1-fill', prefix, layers)).toBeNull()
  })
})
