import type { OfflineRegionStatus } from '@/types/offline.types'

/** What a tile shows beside its title: a progress ring, a spinner, a pulsing dot, a still dot, or text alone. */
export type TileIndicator = 'progress' | 'spinner' | 'live' | 'dot' | 'none'

export interface TileStatusText {
  key: string
  /** Picks the plural form. */
  count?: number
  params?: Record<string, number>
}

export interface TileStatus {
  indicator: TileIndicator
  text: TileStatusText
  error?: boolean
  /** 0–100, for `progress`. */
  percent?: number
}

export interface OfflineAreaProgress {
  status: OfflineRegionStatus
  percent: number
  /** Parts to save, weighting the area in the overall percent. */
  total: number
  /** Parts that couldn't be saved. */
  failed: number
}

function overallPercent(areas: OfflineAreaProgress[]) {
  const total = areas.reduce((sum, area) => sum + area.total, 0)
  if (!total) return Math.floor(areas.reduce((sum, area) => sum + area.percent, 0) / areas.length)
  return Math.floor(areas.reduce((sum, area) => sum + area.percent * area.total, 0) / total)
}

/** Saving beats paused beats failed; saved areas at rest show nothing. */
export function offlineMapsStatus(areas: OfflineAreaProgress[]): TileStatus | null {
  const saving = areas.filter(area => area.status === 'downloading')
  if (saving.length) {
    const percent = overallPercent(saving)
    return { indicator: 'progress', percent, text: { key: 'offlineMaps.region.saving', params: { percent } } }
  }
  const paused = areas.filter(area => area.status === 'paused')
  if (paused.length) {
    return { indicator: 'none', text: { key: 'offlineMaps.region.paused', params: { percent: overallPercent(paused) } } }
  }
  const failed = areas.filter(area => area.status === 'failed').reduce((sum, area) => sum + area.failed, 0)
  if (failed) return { indicator: 'none', error: true, text: { key: 'offlineMaps.region.failed', count: failed } }
  return null
}

/** How the last question ended while Ask wasn't open. */
export type AskUnseen = 'done' | 'error' | null

export function askStatus({ running, unseen }: { running: boolean; unseen: AskUnseen }): TileStatus | null {
  if (running) return { indicator: 'spinner', text: { key: 'dashboard.status.thinking' } }
  if (unseen === 'done') return { indicator: 'dot', text: { key: 'dashboard.status.answerReady' } }
  if (unseen === 'error') return { indicator: 'none', error: true, text: { key: 'ask.error' } }
  return null
}

/** Invitations wait on the user, so they win over sharing, which only reports. */
export function lookoutStatus({ invitations, sharingWith = 0 }: { invitations: number; sharingWith?: number }): TileStatus | null {
  if (invitations > 0) {
    return { indicator: 'dot', text: { key: 'dashboard.status.invitations', count: invitations } }
  }
  if (sharingWith > 0) {
    return { indicator: 'live', text: { key: 'friends.sharing.activeCount', count: sharingWith, params: { n: sharingWith } } }
  }
  return null
}

/** The queue's mutation type prefix for each library tile with offline writes. */
export const LIBRARY_MUTATION_PREFIX = {
  collections: 'bookmark',
  routes: 'route',
  canvases: 'canvas',
} as const

export type LibraryQueueTile = keyof typeof LIBRARY_MUTATION_PREFIX

export interface QueuedChange {
  type: string
  status: 'pending' | 'syncing' | 'failed'
}

export function libraryStatus(queue: QueuedChange[], tile: LibraryQueueTile): TileStatus | null {
  const prefix = `${LIBRARY_MUTATION_PREFIX[tile]}:`
  const mine = queue.filter(change => change.type.startsWith(prefix))
  if (mine.some(change => change.status === 'failed')) {
    return { indicator: 'none', error: true, text: { key: 'offline.sync.failed' } }
  }
  if (!mine.length) return null
  return { indicator: 'none', text: { key: 'offline.sync.pendingCount', count: mine.length, params: { count: mine.length } } }
}
