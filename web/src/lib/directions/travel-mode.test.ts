import { describe, expect, it } from 'vitest'
import { canonicalMode, isServerRouteMode, serverRouteMode } from './travel-mode'

describe('canonicalMode', () => {
  it('maps the planner token for bikes and leaves the rest alone', () => {
    expect(canonicalMode('biking')).toBe('cycling')
    expect(canonicalMode('cycling')).toBe('cycling')
    expect(canonicalMode('transit')).toBe('transit')
    expect(canonicalMode('')).toBe('')
  })
})

describe('serverRouteMode', () => {
  it('knows the modes the router can plan', () => {
    expect(serverRouteMode('biking')).toBe('cycling')
    expect(serverRouteMode('driving')).toBe('driving')
    expect(serverRouteMode('transit')).toBeUndefined()
    expect(isServerRouteMode('walking')).toBe(true)
    expect(isServerRouteMode('transit')).toBe(false)
  })
})
