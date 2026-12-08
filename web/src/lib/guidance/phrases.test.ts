import { describe, expect, test } from 'vitest'
import { announcementText, spokenDistance, unrepeated } from './phrases'
import { translator } from '@/test/fixtures/guidance/nav-routes'
import en from '@/lib/i18n/en-US.json'
import es from '@/lib/i18n/es-ES.json'

const t = translator(en)
const mile = 1609.344

describe('spokenDistance', () => {
  test('miles in the fractions people say', () => {
    expect([0.25, 0.6, 0.8, 1, 1.4, 2.6, 12.3].map(mi => spokenDistance(mi * mile, false, t))).toEqual([
      'a quarter mile', 'half a mile', 'three quarters of a mile', '1 mile', 'a mile and a half', '2 and a half miles', '12 miles',
    ])
    expect(spokenDistance(0.6 * mile, false, translator(es))).toBe('media milla')
  })

  test('kilometres to the half, and feet and metres as the banner shows them', () => {
    expect([1000, 1600, 3300, 4100].map(m => spokenDistance(m, true, t))).toEqual(['1 kilometer', 'a kilometer and a half', '3 and a half kilometers', '4 kilometers'])
    expect(spokenDistance(200, false, t)).toBe('650 feet')
    expect(spokenDistance(420, true, t)).toBe('400 meters')
  })
})

describe('boarding announcements', () => {
  const board = (extra: object) =>
    announcementText({ kind: 'transit', event: 'wait', line: 'A', stop: '42 St', ...extra }, false, t)

  test('say the signed direction where the platform has one', () => {
    expect(board({ headsign: 'Inwood-207 St', direction: 'Uptown & The Bronx' })).toBe('Board the A, Uptown & The Bronx')
  })

  test('fall back to the terminal, then the line alone', () => {
    expect(board({ headsign: 'Inwood-207 St' })).toBe('Board the A toward Inwood-207 St')
    expect(board({})).toBe('Board the A')
  })

  test('say where to stand and what it lines the rider up with', () => {
    const boarding = { section: 'front', target: { kind: 'exit', name: 'Canal St' }, waitSeconds: null }
    expect(board({ headsign: 'Far Rockaway', boarding })).toBe('Board the A toward Far Rockaway. Board near the front for the Canal St exit')
    expect(board({ boarding: { ...boarding, target: { kind: 'transfer', name: '7' } } })).toBe('Board the A. Board near the front for the 7')
    expect(board({ boarding: { ...boarding, target: null } })).toBe('Board the A. Board near the front')
  })

  test('with minutes to spare, send the rider along the platform first', () => {
    const boarding = { section: 'back', target: { kind: 'exit', name: 'Canal St' }, waitSeconds: 270 }
    expect(board({ boarding })).toBe('Board the A. You have 4 min, walk to the back of the platform for the Canal St exit')
    expect(board({ boarding: { ...boarding, target: null } })).toBe('Board the A. You have 4 min, walk to the back of the platform')
  })
})

describe('unrepeated', () => {
  const left = { type: 'turn', modifier: 'left', text: '', coordinate: { lat: 0, lng: 0 }, distance: 0, duration: 0 } as any
  const straight = { ...left, type: 'continue', modifier: 'straight' }
  const say = (text: string, said?: string, own = text, instruction = left) => unrepeated(text, own, said, instruction, t)

  test('a turn already announced is only cued', () => {
    expect(say('Turn left onto Lincoln Place', 'In 110 feet, turn left onto Lincoln Place')).toBe('Turn left')
    expect(say('At the light, turn left onto Lincoln Place', 'At the light, turn left onto Lincoln Place')).toBe('Turn left')
  })

  test('says nothing where even the cue was said', () => {
    expect(say('Turn left', 'In 110 feet, turn left')).toBeNull()
    expect(say('Cross at the light', 'Cross at the light', 'Cross at the light', straight)).toBeNull()
  })

  test('keeps the maneuver chained after it', () => {
    const text = 'Turn left onto Lincoln Place, then turn right onto Rogers Avenue'
    expect(say(text, 'In 110 feet, turn left onto Lincoln Place', 'Turn left onto Lincoln Place')).toBe('Turn left, then turn right onto Rogers Avenue')
  })

  test('anything new is said in full', () => {
    expect(say('Turn left onto Lincoln Place')).toBe('Turn left onto Lincoln Place')
    expect(say('Turn left onto Lincoln Place', 'In 110 feet, turn left onto Sterling Place')).toBe('Turn left onto Lincoln Place')
  })
})
