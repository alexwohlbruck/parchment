import { HOURS_FILTER_ID, type FilterDef } from '@/lib/search/search-filters'

type QueryFilterDef = Pick<FilterDef, 'id' | 'type' | 'defaultValue'>

/** The `sort` and `f.<id>` query params that say what is filtered and how. */
export function filtersToQuery(
  defs: QueryFilterDef[],
  filters: Record<string, unknown>,
  sortBy: string,
): Record<string, string | undefined> {
  const q: Record<string, string | undefined> = {}

  if (sortBy !== 'relevance') {
    q.sort = sortBy
  }

  for (const def of defs) {
    const value = filters[def.id]
    if (value === undefined || value === null) continue
    if (value === def.defaultValue) continue
    if (Array.isArray(value) && value.length === 0) continue
    if (def.type === 'toggle') {
      q[`f.${def.id}`] = '1'
    } else if (Array.isArray(value)) {
      q[`f.${def.id}`] = value.join(',')
    } else {
      q[`f.${def.id}`] = String(value)
    }
  }
  return q
}

/** The filter one query param sets, or null when it is not a filter we know. */
export function parseFilterParam(
  key: string,
  raw: unknown,
  defs: QueryFilterDef[],
): { id: string; value: string | boolean | string[] } | null {
  if (!key.startsWith('f.') || typeof raw !== 'string') return null
  // Links saved before hours became one filter carry `f.openNow=1`.
  if (key === 'f.openNow') return { id: HOURS_FILTER_ID, value: 'now' }
  const filterId = key.slice(2)
  const def = defs.find(d => d.id === filterId)
  if (!def) return null
  if (def.type === 'toggle') {
    // A check field's filter also arrives as its tag value, `yes`.
    return { id: filterId, value: raw === '1' || raw === 'yes' }
  }
  if (def.type === 'multi-select') {
    return { id: filterId, value: raw.split(',').filter(Boolean) }
  }
  return { id: filterId, value: raw }
}
