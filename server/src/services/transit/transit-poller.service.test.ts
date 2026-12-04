/**
 * Unit tests for the transit vehicle poller.
 *
 * Pure in-memory — no DB, no real WebSocket connections.
 */

import { describe, test, expect, beforeEach } from 'bun:test'
import {
  subscribe,
  unsubscribe,
  updateBounds,
  onConnectionClosed,
} from './transit-poller.service'
import type { Connection } from '../realtime/registry.service'

function makeConn(id: string): { conn: Connection; sent: string[] } {
  const sent: string[] = []
  return {
    sent,
    conn: {
      id,
      send: (data: string) => { sent.push(data) },
    },
  }
}

const bounds = { north: 40.8, south: 40.7, east: -73.9, west: -74.0 }

// Note: we can't easily reset the module state between tests since
// the subscribers Map is module-private. Tests are written to be
// order-independent by using unique connection IDs.

describe('transit-poller subscribe/unsubscribe', () => {
  test('subscribe accepts valid bounds', () => {
    const { conn } = makeConn('test-sub-1')
    // Should not throw
    subscribe('test-sub-1', 'user-a', conn, bounds)
    // Clean up
    unsubscribe('test-sub-1')
  })

  test('unsubscribe removes the subscriber', () => {
    const { conn } = makeConn('test-unsub-1')
    subscribe('test-unsub-1', 'user-a', conn, bounds)
    unsubscribe('test-unsub-1')
    // Double unsubscribe should not throw
    unsubscribe('test-unsub-1')
  })

  test('onConnectionClosed cleans up subscriber', () => {
    const { conn } = makeConn('test-close-1')
    subscribe('test-close-1', 'user-a', conn, bounds)
    onConnectionClosed('test-close-1')
    // Should not throw even if already removed
    onConnectionClosed('test-close-1')
  })

  test('updateBounds does not throw for unknown connection', () => {
    updateBounds('nonexistent-conn', bounds)
  })

  test('subscribe rejects when the global cap is reached', () => {
    const conns: string[] = []
    for (let i = 0; i < 100; i++) {
      const id = `cap-test-${i}`
      conns.push(id)
      const { conn } = makeConn(id)
      expect(subscribe(id, `user-${i}`, conn, bounds)).toBe(true)
    }

    const { conn: overflow } = makeConn('cap-overflow')
    expect(subscribe('cap-overflow', 'user-late', overflow, bounds)).toBe(false)

    for (const id of conns) unsubscribe(id)
  })

  test('one user cannot take more than their share of the pool', () => {
    const ids = Array.from({ length: 5 }, (_, i) => `hog-${i}`)
    for (const id of ids) expect(subscribe(id, 'user-hog', makeConn(id).conn, bounds)).toBe(true)

    expect(subscribe('hog-extra', 'user-hog', makeConn('hog-extra').conn, bounds)).toBe(false)
    expect(subscribe('other-1', 'user-other', makeConn('other-1').conn, bounds)).toBe(true)

    unsubscribe(ids[0]!)
    expect(subscribe('hog-extra', 'user-hog', makeConn('hog-extra').conn, bounds)).toBe(true)

    for (const id of [...ids, 'hog-extra', 'other-1']) unsubscribe(id)
  })

  test('re-subscribing same connection updates bounds without hitting cap', () => {
    const { conn } = makeConn('test-resub-1')
    subscribe('test-resub-1', 'user-a', conn, bounds)

    const newBounds = { north: 41.0, south: 40.5, east: -73.5, west: -74.5 }
    expect(subscribe('test-resub-1', 'user-a', conn, newBounds)).toBe(true)

    // Should not throw — same connectionId, just updated bounds
    unsubscribe('test-resub-1')
  })
})
