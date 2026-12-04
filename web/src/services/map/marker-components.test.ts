import { describe, expect, it } from 'vitest'
import { markerComponent, setMarkerComponents } from './marker-components'

describe('marker component registry', () => {
  it('returns the component registered under a key', () => {
    const tracker = { name: 'Tracker' }
    setMarkerComponents({ tracker })
    expect(markerComponent('tracker')).toBe(tracker)
  })

  it('throws for a key nothing registered', () => {
    setMarkerComponents({})
    expect(() => markerComponent('note')).toThrow('"note" is not registered')
  })
})
