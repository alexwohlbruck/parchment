import { describe, expect, test } from 'bun:test'
import {
  NOTICE_MAX_ATTEMPTS,
  isHostedBy,
  noticeRetryDelayMs,
  remotePeerDomains,
} from './account-deletion'

describe('remotePeerDomains', () => {
  test('dedupes peer domains case-insensitively and leaves out our own', () => {
    expect(
      remotePeerDomains(
        ['ann@peer.one', 'bob@Peer.One', 'me@home.test', 'cat@peer.two:8443', 'dan@HOME.test'],
        'home.test',
      ),
    ).toEqual(['peer.one', 'peer.two:8443'])
  })

  test('skips malformed handles', () => {
    expect(remotePeerDomains(['not-a-handle', 'a@b@c', '@peer.one'], 'home.test')).toEqual([])
  })
})

describe('noticeRetryDelayMs', () => {
  test('doubles from a minute and caps at 12 hours', () => {
    expect(noticeRetryDelayMs(1)).toBe(60_000)
    expect(noticeRetryDelayMs(2)).toBe(120_000)
    expect(noticeRetryDelayMs(NOTICE_MAX_ATTEMPTS - 1)).toBe(12 * 60 * 60_000)
  })

  test('gives up after the last attempt', () => {
    expect(noticeRetryDelayMs(NOTICE_MAX_ATTEMPTS)).toBeNull()
  })
})

describe('isHostedBy', () => {
  test('accepts a handle on the sending server', () => {
    expect(isHostedBy('ann@Peer.One', 'peer.one')).toBe(true)
  })

  test('rejects a handle on another server', () => {
    expect(isHostedBy('ann@victim.test', 'peer.one')).toBe(false)
    expect(isHostedBy('ann@peer.one.evil', 'peer.one')).toBe(false)
  })

  test('rejects a malformed handle', () => {
    expect(isHostedBy('peer.one', 'peer.one')).toBe(false)
  })
})
