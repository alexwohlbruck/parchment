import type { RouteEdgeSegment } from '@/types/directions.types'
import type { Translate } from '@/lib/i18n/translate.types'
import { getEdgeCategory, type RouteProfileType } from './route-profile-colors'

export interface ProfileStat { key: string; labelKey: string; color: string; percentage: number }

/** Share of distance in each of a profile's categories, largest first. */
export function profileStats(segments: RouteEdgeSegment[], profile: RouteProfileType): ProfileStat[] {
  const totals = new Map<string, { distance: number; labelKey: string; color: string }>()
  let total = 0
  for (const seg of segments) {
    const cat = getEdgeCategory(profile, seg)
    const dist = seg.endDistance - seg.startDistance
    total += dist
    const existing = totals.get(cat.group)
    if (existing) existing.distance += dist
    else totals.set(cat.group, { distance: dist, labelKey: cat.labelKey, color: cat.color })
  }
  if (total === 0) return []
  return [...totals.entries()]
    .map(([group, g]) => ({ key: group, labelKey: g.labelKey, color: g.color, percentage: Math.round((g.distance / total) * 100) }))
    .filter(g => g.percentage > 0)
    .sort((a, b) => b.percentage - a.percentage)
}

/** One line for a profile's stats: its main category, or that it is mixed. */
export function profileSummary(stats: ProfileStat[], profile: RouteProfileType, t: Translate): string {
  if (!stats.length) return ''
  const [top, next] = stats
  const label = (stat: ProfileStat) => t(stat.labelKey)
  if (top.percentage >= 90) return label(top)
  if (top.percentage >= 65) return t('directions.colorBy.mostly', { label: label(top).toLowerCase() })
  if (stats.length === 2 && next.percentage >= 25) {
    return t('directions.colorBy.pair', { first: label(top), second: label(next).toLowerCase() })
  }
  return t(`directions.colorBy.mixed.${profile}`)
}
