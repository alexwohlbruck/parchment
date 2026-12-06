import { describe, expect, it } from 'vitest'
import { excludedFor, fitsSelection, plannedMode, toggleMode } from './mode-selection'

describe('toggleMode', () => {
  it('turns a mode on, then off again back to every mode', () => {
    const transit = toggleMode([], 'transit')
    expect(transit).toEqual(['transit'])
    expect(toggleMode(transit, 'transit')).toEqual([])
  })

  it('keeps the modes in a fixed order whatever order they were tapped in', () => {
    expect(toggleMode(['transit'], 'biking')).toEqual(['biking', 'transit'])
  })
})

describe('plannedMode', () => {
  it('plans one mode as itself and several as every mode', () => {
    expect(plannedMode([])).toBe('multi')
    expect(plannedMode(['biking'])).toBe('biking')
    expect(plannedMode(['biking', 'transit'])).toBe('multi')
  })
})

describe('excludedFor', () => {
  it('leaves the standing exclusions alone for every mode or a single one', () => {
    expect(excludedFor([], ['driving'])).toEqual(['driving'])
    expect(excludedFor(['transit'], ['driving'])).toEqual(['driving'])
  })

  it('leaves out every mode not picked, bike share with the bike', () => {
    expect(excludedFor(['biking', 'transit'], [])).toEqual(['driving'])
    expect(excludedFor(['walking', 'driving'], []).sort()).toEqual(['bikeshare', 'biking', 'transit'])
  })

  it('lets a pick override a standing exclusion', () => {
    expect(excludedFor(['driving', 'transit'], ['driving', 'rideshare']).sort())
      .toEqual(['bikeshare', 'biking', 'rideshare'])
  })
})

describe('fitsSelection', () => {
  const walk = [{ mode: 'walking' }]
  const ride = [{ mode: 'walking' }, { mode: 'transit' }]

  it('drops a walk the whole way unless walking was picked', () => {
    expect(fitsSelection(['biking', 'transit'], walk)).toBe(false)
    expect(fitsSelection(['biking', 'transit'], ride)).toBe(true)
    expect(fitsSelection(['walking', 'transit'], walk)).toBe(true)
  })
})
