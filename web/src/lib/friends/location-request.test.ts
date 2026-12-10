import { describe, expect, test } from 'vitest'
import { isLiveActive, isUpdating, isWaiting, shouldRequest } from './location-request'
import { LIVE_MAX_MS, REQUEST_FRESH_MS } from './friend-location'

const now = Date.parse('2026-12-10T12:00:00Z')
const at = (offsetMs: number) => new Date(now + offsetMs)

describe('shouldRequest', () => {
  test('asks when there is no fix or it is a minute old', () => {
    expect(shouldRequest(null, now)).toBe(true)
    expect(shouldRequest(at(-REQUEST_FRESH_MS), now)).toBe(true)
  })

  test('does not ask for a fix under a minute old', () => {
    expect(shouldRequest(at(-REQUEST_FRESH_MS + 1), now)).toBe(false)
  })
})

describe('isWaiting', () => {
  test('only requested and pending answers wait on a device', () => {
    expect(isWaiting('requested')).toBe(true)
    expect(isWaiting('pending')).toBe(true)
    for (const status of ['fresh', 'throttled', 'unavailable'] as const) {
      expect(isWaiting(status)).toBe(false)
    }
  })
})

describe('isUpdating', () => {
  const pending = { requestedAt: at(-5_000).toISOString(), expiresAt: at(15_000).toISOString() }

  test('shows while waiting for a newer fix', () => {
    expect(isUpdating(pending, at(-60_000), now)).toBe(true)
    expect(isUpdating(pending, null, now)).toBe(true)
  })

  test('stops once a fix newer than the request arrives', () => {
    expect(isUpdating(pending, at(-1_000), now)).toBe(false)
  })

  test('stops when the request expires', () => {
    expect(isUpdating(pending, null, now + 15_000)).toBe(false)
  })

  test('nothing pending, nothing shown', () => {
    expect(isUpdating(null, null, now)).toBe(false)
  })
})

describe('isLiveActive', () => {
  test('runs for 5 min after the last interaction', () => {
    expect(isLiveActive(now - LIVE_MAX_MS + 1, now)).toBe(true)
    expect(isLiveActive(now - LIVE_MAX_MS, now)).toBe(false)
  })
})
