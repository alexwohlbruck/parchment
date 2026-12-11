import { describe, expect, it } from 'vitest'
import { askStatus, libraryStatus, lookoutStatus, offlineMapsStatus, type OfflineAreaProgress } from './tile-status'

const area = (status: OfflineAreaProgress['status'], percent: number, total = 100, failed = 0): OfflineAreaProgress => ({
  status,
  percent,
  total,
  failed,
})

describe('offlineMapsStatus', () => {
  it('weights the overall percent by each saving area’s size', () => {
    expect(offlineMapsStatus([area('downloading', 10, 300), area('downloading', 90, 100), area('ready', 100)])).toEqual({
      indicator: 'progress',
      percent: 30,
      text: { key: 'offlineMaps.region.saving', params: { percent: 30 } },
    })
  })

  it('averages areas whose size is not known yet', () => {
    expect(offlineMapsStatus([area('downloading', 20, 0), area('downloading', 41, 0)])?.percent).toBe(30)
  })

  it('shows saving over paused, and paused over failed', () => {
    expect(offlineMapsStatus([area('paused', 50), area('downloading', 5)])?.text.key).toBe('offlineMaps.region.saving')
    expect(offlineMapsStatus([area('failed', 100, 100, 2), area('paused', 47)])).toEqual({
      indicator: 'none',
      text: { key: 'offlineMaps.region.paused', params: { percent: 47 } },
    })
  })

  it('counts the parts that failed across areas', () => {
    expect(offlineMapsStatus([area('failed', 100, 100, 2), area('failed', 100, 50, 1)])).toEqual({
      indicator: 'none',
      error: true,
      text: { key: 'offlineMaps.region.failed', count: 3 },
    })
  })

  it('is quiet when every area is saved, or there are none', () => {
    expect(offlineMapsStatus([area('ready', 100)])).toBeNull()
    expect(offlineMapsStatus([])).toBeNull()
  })
})

describe('askStatus', () => {
  it('spins while a question runs, even with an earlier answer unseen', () => {
    expect(askStatus({ running: true, unseen: 'done' })?.indicator).toBe('spinner')
  })

  it('says an answer that finished elsewhere is ready, or that it failed', () => {
    expect(askStatus({ running: false, unseen: 'done' })?.text.key).toBe('dashboard.status.answerReady')
    expect(askStatus({ running: false, unseen: 'error' })).toMatchObject({ error: true, text: { key: 'ask.error' } })
    expect(askStatus({ running: false, unseen: null })).toBeNull()
  })
})

describe('lookoutStatus', () => {
  it('puts invitations before live sharing', () => {
    expect(lookoutStatus({ invitations: 2, sharingWith: 1 })).toEqual({
      indicator: 'dot',
      text: { key: 'dashboard.status.invitations', count: 2 },
    })
  })

  it('shows sharing as live, with the friend count', () => {
    expect(lookoutStatus({ invitations: 0, sharingWith: 3 })).toEqual({
      indicator: 'live',
      text: { key: 'friends.sharing.activeCount', count: 3, params: { n: 3 } },
    })
    expect(lookoutStatus({ invitations: 0, sharingWith: 0 })).toBeNull()
  })
})

describe('libraryStatus', () => {
  const queue = [
    { type: 'bookmark:create', status: 'pending' as const },
    { type: 'bookmark:update', status: 'syncing' as const },
    { type: 'canvas:update', status: 'failed' as const },
    { type: 'canvas:create', status: 'pending' as const },
  ]

  it('counts only the tile’s own changes', () => {
    expect(libraryStatus(queue, 'collections')).toEqual({
      indicator: 'none',
      text: { key: 'offline.sync.pendingCount', count: 2, params: { count: 2 } },
    })
    expect(libraryStatus(queue, 'routes')).toBeNull()
  })

  it('says a change couldn’t sync before counting the rest', () => {
    expect(libraryStatus(queue, 'canvases')).toMatchObject({ error: true, text: { key: 'offline.sync.failed' } })
  })
})
