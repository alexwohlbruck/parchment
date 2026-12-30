import { describe, expect, it } from 'vitest'
import {
  PhotorealisticSession,
  RENEW_INTERVAL_MS,
  isPhotorealisticRefusal,
  photorealisticVerdict,
  sessionOf,
  type PhotorealisticAttempt,
} from './photorealistic-session'

describe('isPhotorealisticRefusal', () => {
  it('stops on a spent budget, a missing permission or session, and an unconfigured key', () => {
    expect([401, 403, 429, 501].every(isPhotorealisticRefusal)).toBe(true)
  })

  it('keeps going through failures that may pass', () => {
    expect([200, 304, 404, 500, 502, 503].some(isPhotorealisticRefusal)).toBe(false)
  })
})

describe('photorealisticVerdict', () => {
  const expired: PhotorealisticAttempt = {
    status: 400,
    sentSession: 'old',
    session: 'old',
    renewing: false,
    renewedAt: null,
    now: RENEW_INTERVAL_MS * 3,
  }

  it('renews a session Google calls expired', () => {
    expect(photorealisticVerdict(expired)).toBe('renew')
  })

  it('stops on a refusal even mid-session', () => {
    expect([403, 429, 501].map(status => photorealisticVerdict({ ...expired, status }))).toEqual([
      'refuse',
      'refuse',
      'refuse',
    ])
  })

  it('keeps a bad request that carried no session, such as the root', () => {
    expect(photorealisticVerdict({ ...expired, sentSession: null })).toBe('keep')
  })

  it('keeps answers that are not about the session', () => {
    expect([200, 404, 500].map(status => photorealisticVerdict({ ...expired, status }))).toEqual([
      'keep',
      'keep',
      'keep',
    ])
  })

  it('retries with the current session while a renewal runs or after one landed', () => {
    expect(photorealisticVerdict({ ...expired, renewing: true })).toBe('retry')
    expect(photorealisticVerdict({ ...expired, session: 'new' })).toBe('retry')
  })

  it('renews at most once per interval', () => {
    const renewedAt = expired.now - RENEW_INTERVAL_MS + 1
    expect(photorealisticVerdict({ ...expired, renewedAt })).toBe('keep')
    expect(photorealisticVerdict({ ...expired, renewedAt: expired.now - RENEW_INTERVAL_MS })).toBe('renew')
  })
})

describe('sessionOf', () => {
  it('finds the session in the first content link of the tree', () => {
    const tileset = {
      root: {
        children: [{ children: [{ content: { uri: '/v1/3dtiles/datasets/a/files/x.json?session=fresh' } }] }],
      },
    }
    expect(sessionOf(tileset)).toBe('fresh')
  })

  it('is null for a tileset without one', () => {
    expect(sessionOf({ root: { content: { uri: '/v1/3dtiles/x.glb' } } })).toBeNull()
    expect(sessionOf(null)).toBeNull()
  })
})

describe('PhotorealisticSession', () => {
  const base = 'https://api.test/proxy/google/3dtiles/'

  it('leaves requests alone until a session is seen', () => {
    expect(new PhotorealisticSession().sign(`${base}root.json`)).toBe(`${base}root.json`)
  })

  it('carries the first session to requests without one', () => {
    const session = new PhotorealisticSession()
    session.sign(`${base}datasets/a/files/x.json?session=one`)
    session.sign(`${base}datasets/a/files/y.json?session=two`)
    expect(session.sign(`${base}datasets/a/files/z.glb`)).toBe(`${base}datasets/a/files/z.glb?session=one`)
  })

  it('keeps a session a request already has', () => {
    const session = new PhotorealisticSession()
    session.sign(`${base}a.json?session=one`)
    expect(session.sign(`${base}b.json?session=two`)).toBe(`${base}b.json?session=two`)
  })

  it('replaces every session once renewed', () => {
    const session = new PhotorealisticSession()
    session.sign(`${base}a.json?session=old`)
    session.renew('new')
    expect(session.sign(`${base}b.glb?session=old`)).toBe(`${base}b.glb?session=new`)
    expect(session.sign(`${base}c.glb`)).toBe(`${base}c.glb?session=new`)
  })
})
