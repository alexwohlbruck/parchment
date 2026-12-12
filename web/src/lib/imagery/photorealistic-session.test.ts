import { describe, expect, it } from 'vitest'
import { PhotorealisticSession, isPhotorealisticRefusal } from './photorealistic-session'

describe('isPhotorealisticRefusal', () => {
  it('stops on a spent budget, a missing permission or session, and an unconfigured key', () => {
    expect([401, 403, 429, 501].every(isPhotorealisticRefusal)).toBe(true)
  })

  it('keeps going through failures that may pass', () => {
    expect([200, 304, 404, 500, 502, 503].some(isPhotorealisticRefusal)).toBe(false)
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
})
