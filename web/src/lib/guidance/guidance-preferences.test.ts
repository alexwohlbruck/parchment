import { describe, expect, it } from 'vitest'
import { nextSoundMode } from './guidance-preferences'

describe('nextSoundMode', () => {
  it('cycles all, alerts, silent and back', () => {
    expect(nextSoundMode('all')).toBe('alerts')
    expect(nextSoundMode('alerts')).toBe('silent')
    expect(nextSoundMode('silent')).toBe('all')
  })
})
