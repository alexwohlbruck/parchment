import { describe, expect, it } from 'vitest'
import { CACHED_AT_HEADER, TILE_FRESH_MS, isFreshTile, stampCachedAt } from './tile-freshness'

describe('isFreshTile', () => {
  const now = 1_800_000_000_000

  it('takes a tile cached within the window', () => {
    expect(isFreshTile(String(now - 60_000), now)).toBe(true)
  })

  it('refuses an old tile, an unstamped one and one from the future', () => {
    expect(isFreshTile(String(now - TILE_FRESH_MS), now)).toBe(false)
    expect(isFreshTile(null, now)).toBe(false)
    expect(isFreshTile('soon', now)).toBe(false)
    expect(isFreshTile(String(now + 1000), now)).toBe(false)
  })
})

describe('stampCachedAt', () => {
  it('keeps the body, status and headers, and adds the stamp', async () => {
    const stamped = stampCachedAt(new Response('tile', { status: 200, headers: { 'content-type': 'application/x-protobuf' } }), 42)
    expect(stamped.headers.get(CACHED_AT_HEADER)).toBe('42')
    expect(stamped.headers.get('content-type')).toBe('application/x-protobuf')
    expect(await stamped.text()).toBe('tile')
  })
})
