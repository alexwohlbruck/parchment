import { describe, it, expect } from 'vitest'
import {
  crosshairAction,
  isComplete,
  TOOL_AUTOCOMPLETES,
  TOOL_MINIMUM,
} from './annotation-tools'

describe('tool rules', () => {
  it('finishes the tools that know when they are done, and no others', () => {
    expect(TOOL_AUTOCOMPLETES.pin).toBe(true)
    expect(TOOL_AUTOCOMPLETES.rectangle).toBe(true)
    expect(TOOL_AUTOCOMPLETES.circle).toBe(true)
    expect(TOOL_AUTOCOMPLETES.line).toBe(false)
    expect(TOOL_AUTOCOMPLETES.polygon).toBe(false)
  })

  it('knows how many clicks each tool needs', () => {
    expect(isComplete('polygon', TOOL_MINIMUM.polygon)).toBe(true)
    expect(isComplete('polygon', TOOL_MINIMUM.polygon - 1)).toBe(false)
  })
})

describe('crosshairAction', () => {
  it('names what Add point does at the crosshair', () => {
    expect(crosshairAction('line', 2, false)).toBe('addPoint')
    expect(crosshairAction('polygon', 3, true)).toBe('close')
    expect(crosshairAction('line', 3, true)).toBe('addPoint')
    expect(crosshairAction('circle', 0, false)).toBe('setCenter')
    expect(crosshairAction('circle', 1, false)).toBe('setRadius')
    expect(crosshairAction('isochrone', 0, false)).toBe('startHere')
  })
})
