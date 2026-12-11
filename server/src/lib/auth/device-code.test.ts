import { describe, expect, test } from 'bun:test'
import {
  USER_CODE_ALPHABET,
  generateUserCode,
  normalizeUserCode,
  pollOutcome,
} from './device-code'

describe('user codes', () => {
  test('are 6 characters from an alphabet without look-alikes', () => {
    for (const ambiguous of '0O1IL') expect(USER_CODE_ALPHABET).not.toContain(ambiguous)
    for (let i = 0; i < 200; i++) {
      const code = generateUserCode()
      expect(code).toMatch(/^[A-Z2-9]{6}$/)
      expect(normalizeUserCode(code)).toBe(code)
    }
  })

  test('accept the code however it was typed', () => {
    expect(normalizeUserCode('abc-def')).toBe('ABCDEF')
    expect(normalizeUserCode(' ABC DEF ')).toBe('ABCDEF')
  })

  test('refuse the wrong length or a character the alphabet leaves out', () => {
    expect(normalizeUserCode('ABCDE')).toBeNull()
    expect(normalizeUserCode('ABCDEFG')).toBeNull()
    expect(normalizeUserCode('ABCDE0')).toBeNull()
    expect(normalizeUserCode('ABCDEI')).toBeNull()
  })
})

describe('pollOutcome', () => {
  const now = new Date('2026-12-11T12:00:00Z')
  const later = new Date(now.getTime() + 60_000)
  const secondsAgo = (s: number) => new Date(now.getTime() - s * 1000)

  test('keeps a waiting watch polling at the interval', () => {
    expect(pollOutcome({ status: 'pending', expiresAt: later, lastPolledAt: null }, now)).toBe('authorization_pending')
    expect(pollOutcome({ status: 'pending', expiresAt: later, lastPolledAt: secondsAgo(5) }, now)).toBe('authorization_pending')
    expect(pollOutcome({ status: 'pending', expiresAt: later, lastPolledAt: secondsAgo(4.7) }, now)).toBe('authorization_pending')
  })

  test('tells a watch polling faster than the interval to slow down', () => {
    expect(pollOutcome({ status: 'pending', expiresAt: later, lastPolledAt: secondsAgo(2) }, now)).toBe('slow_down')
  })

  test('reports approval and denial', () => {
    expect(pollOutcome({ status: 'approved', expiresAt: later, lastPolledAt: secondsAgo(1) }, now)).toBe('approved')
    expect(pollOutcome({ status: 'denied', expiresAt: later, lastPolledAt: null }, now)).toBe('denied')
  })

  test('expiry wins over every status', () => {
    for (const status of ['pending', 'approved', 'denied'] as const) {
      expect(pollOutcome({ status, expiresAt: now, lastPolledAt: null }, now)).toBe('expired')
    }
  })
})
