import { describe, test, expect } from 'bun:test'
import {
  LocationRequestTracker,
  LOOK_COALESCE_MS,
  SHARER_HOURLY_LIMIT,
  VIEWER_HOURLY_LIMIT,
} from './location-request'

const SHARER = 'sharer-1'
const DEVICE = 'device-1'

function ask(tracker: LocationRequestTracker, viewerHandle: string, now: number, heldAt: number | null = null) {
  return tracker.askFriend({ viewerHandle, sharerUserId: SHARER, deviceId: DEVICE, heldAt, now })
}

describe('LocationRequestTracker.askFriend', () => {
  test('a held location under 60 s old is fresh and sends nothing', () => {
    const tracker = new LocationRequestTracker()
    expect(ask(tracker, 'a@x', 100_000, 50_000).action).toBe('fresh')
  })

  test('viewers within 20 s join one request', () => {
    const tracker = new LocationRequestTracker()
    const first = ask(tracker, 'a@x', 0)
    const second = ask(tracker, 'b@x', 19_000)
    expect(first.action).toBe('send')
    expect(second.action).toBe('join')
    if (first.action !== 'send' || second.action !== 'join') throw new Error()
    expect(second.request.requestId).toBe(first.request.requestId)
    expect([...first.request.viewers]).toEqual(['a@x', 'b@x'])
  })

  test('the same viewer gets one push per 30 s', () => {
    const tracker = new LocationRequestTracker()
    ask(tracker, 'a@x', 0)
    expect(ask(tracker, 'a@x', 25_000).action).toBe('join')
    expect(ask(tracker, 'a@x', 25_000, 5_000).action).toBe('fresh')
    expect(ask(tracker, 'a@x', 30_000).action).toBe('send')
  })

  test('another viewer after the 20 s window triggers a new push', () => {
    const tracker = new LocationRequestTracker()
    ask(tracker, 'a@x', 0)
    expect(ask(tracker, 'b@x', 21_000).action).toBe('send')
  })

  test('the sharer is throttled after 30 pushes an hour', () => {
    const tracker = new LocationRequestTracker()
    for (let i = 0; i < SHARER_HOURLY_LIMIT; i++) {
      expect(ask(tracker, `v${i}@x`, i * 21_000).action).toBe('send')
    }
    const over = ask(tracker, 'late@x', SHARER_HOURLY_LIMIT * 21_000)
    expect(over.action).toBe('throttled')
    if (over.action === 'throttled') expect(over.retryAfter).toBeGreaterThan(0)
  })

  test('a viewer over 60 asks an hour is limited before anything else', () => {
    const tracker = new LocationRequestTracker()
    for (let i = 0; i < VIEWER_HOURLY_LIMIT; i++) ask(tracker, 'a@x', i * 1_000, i * 1_000)
    expect(ask(tracker, 'a@x', 61_000, 61_000).action).toBe('viewer-limited')
  })
})

describe('LocationRequestTracker.admits', () => {
  test('only the viewers of an open friend request may be answered', () => {
    const tracker = new LocationRequestTracker()
    const sent = ask(tracker, 'a@x', 0)
    if (sent.action !== 'send') throw new Error()
    const id = sent.request.requestId
    expect(tracker.admits(SHARER, 'a@x', id, 10_000)).toBe(true)
    expect(tracker.admits(SHARER, 'b@x', id, 10_000)).toBe(false)
    expect(tracker.admits('other', 'a@x', id, 10_000)).toBe(false)
    expect(tracker.admits(SHARER, 'a@x', 'forged', 10_000)).toBe(false)
    expect(tracker.admits(SHARER, 'a@x', id, 61_000)).toBe(false)
  })

  test('a device locate never admits a friend answer', () => {
    const tracker = new LocationRequestTracker()
    const sent = tracker.askDevice(SHARER, DEVICE, 0)
    if (sent.action !== 'send') throw new Error()
    expect(tracker.admits(SHARER, 'a@x', sent.request.requestId, 1_000)).toBe(false)
  })
})

describe('LocationRequestTracker.askDevice', () => {
  test('one locate a minute per device', () => {
    const tracker = new LocationRequestTracker()
    expect(tracker.askDevice('u', 'd1', 0).action).toBe('send')
    expect(tracker.askDevice('u', 'd1', 30_000).action).toBe('throttled')
    expect(tracker.askDevice('u', 'd2', 30_000).action).toBe('send')
    expect(tracker.askDevice('u', 'd1', 60_000).action).toBe('send')
  })
})

describe('LocationRequestTracker.shouldNotifyLook', () => {
  test('an open notifies once per 15 min', () => {
    const tracker = new LocationRequestTracker()
    expect(tracker.shouldNotifyLook('a@x', SHARER, 'open', 0)).toBe(true)
    expect(tracker.shouldNotifyLook('a@x', SHARER, 'open', 60_000)).toBe(false)
    expect(tracker.shouldNotifyLook('a@x', SHARER, 'open', LOOK_COALESCE_MS + 60_000)).toBe(true)
  })

  test('live repeats after an open do not notify', () => {
    const tracker = new LocationRequestTracker()
    tracker.shouldNotifyLook('a@x', SHARER, 'open', 0)
    expect(tracker.shouldNotifyLook('a@x', SHARER, 'live', 2 * 60_000)).toBe(false)
  })

  test('a live with no recent open counts as an open', () => {
    const tracker = new LocationRequestTracker()
    expect(tracker.shouldNotifyLook('a@x', SHARER, 'live', 0)).toBe(true)
  })

  test('viewers are coalesced separately', () => {
    const tracker = new LocationRequestTracker()
    tracker.shouldNotifyLook('a@x', SHARER, 'open', 0)
    expect(tracker.shouldNotifyLook('b@x', SHARER, 'open', 1_000)).toBe(true)
  })
})
