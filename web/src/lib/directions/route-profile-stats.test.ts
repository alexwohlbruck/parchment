import { describe, expect, it } from 'vitest'
import en from '@/lib/i18n/en-US.json'
import es from '@/lib/i18n/es-ES.json'
import { translator } from '@/test/fixtures/guidance/nav-routes'
import { PROFILE_TABS, SURFACE_CATEGORIES, INCLINE_CATEGORIES, STRESS_CATEGORIES, INFRASTRUCTURE_CATEGORIES } from './route-profile-colors'
import { profileStats, profileSummary } from './route-profile-stats'
import type { RouteEdgeSegment } from '@/types/directions.types'

const t = translator(en)
const edge = (from: number, to: number, surface: string) =>
  ({ startDistance: from, endDistance: to, surface }) as RouteEdgeSegment

describe('profileStats', () => {
  it('shares distance between categories, largest first, merging a group', () => {
    const stats = profileStats([edge(0, 60, 'paved'), edge(60, 80, 'paved_smooth'), edge(80, 100, 'gravel')], 'surface')
    expect(stats.map(s => [s.key, s.labelKey, s.percentage])).toEqual([
      ['paved', 'directions.colorBy.surface.paved', 80],
      ['unpaved', 'directions.colorBy.surface.gravel', 20],
    ])
  })
})

describe('profileSummary', () => {
  const stat = (labelKey: string, percentage: number) => ({ key: labelKey, labelKey, color: '', percentage })
  const paved = 'directions.colorBy.surface.paved'
  const gravel = 'directions.colorBy.surface.gravel'
  const dirt = 'directions.colorBy.surface.dirt'

  it('names the one category that covers nearly all of it', () => {
    expect(profileSummary([stat(paved, 95), stat(gravel, 5)], 'surface', t)).toBe('Paved')
  })

  it('says mostly, a pair, or mixed as the split evens out', () => {
    expect(profileSummary([stat(paved, 70), stat(gravel, 30)], 'surface', t)).toBe('Mostly paved')
    expect(profileSummary([stat(paved, 60), stat(gravel, 40)], 'surface', t)).toBe('Paved & gravel')
    expect(profileSummary([stat(paved, 50), stat(gravel, 30), stat(dirt, 20)], 'surface', t)).toBe('Mixed surfaces')
  })

  it('reads in Spanish', () => {
    expect(profileSummary([stat(paved, 70), stat(gravel, 30)], 'surface', translator(es))).toBe('Mayormente asfaltado')
  })
})

describe('colour-by labels', () => {
  const keys = [
    ...PROFILE_TABS.map(tab => tab.labelKey),
    ...[SURFACE_CATEGORIES, INCLINE_CATEGORIES, STRESS_CATEGORIES, INFRASTRUCTURE_CATEGORIES]
      .flatMap(categories => Object.values(categories).map(c => c.labelKey)),
    ...PROFILE_TABS.map(tab => `directions.colorBy.mixed.${tab.id}`),
  ]

  it.each(keys)('%s resolves in both locales', key => {
    expect(() => t(key)).not.toThrow()
    expect(() => translator(es)(key)).not.toThrow()
  })
})
