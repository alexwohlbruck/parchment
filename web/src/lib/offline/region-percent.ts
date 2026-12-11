import type { OfflineRegion } from '@/types/offline.types'

export function regionPercent(region: Pick<OfflineRegion, 'saved' | 'failed' | 'total'>) {
  return region.total ? Math.floor(((region.saved + region.failed) / region.total) * 100) : 0
}
