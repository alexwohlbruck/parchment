import type { Address, RelatedParent } from '@/types/place.types'

/** The server's English preset names for neighbourhoods, suburbs and towns. */
const SETTLEMENTS = new Set(['neighborhood', 'neighbourhood', 'suburb', 'quarter', 'borough', 'hamlet', 'village', 'town', 'city'])

/** The smallest town-like area around an offline area's centre (`containers` run most specific first), else its address's. */
export function pickAreaName(
  containers: Pick<RelatedParent, 'name' | 'placeType'>[],
  address?: Pick<Address, 'neighborhood' | 'locality' | 'region'>,
): string | null {
  const settlement = containers.find(c => c.name && SETTLEMENTS.has(c.placeType?.toLowerCase() ?? ''))
  return settlement?.name || address?.neighborhood || address?.locality || address?.region || null
}

/** `name`, else `name · dated`, else that with a count, whichever no saved area uses yet. */
export function uniqueAreaName(name: string, taken: string[], dated: string): string {
  const used = new Set(taken)
  if (!used.has(name)) return name
  const withDate = `${name} · ${dated}`
  if (!used.has(withDate)) return withDate
  let n = 2
  while (used.has(`${withDate} · ${n}`)) n++
  return `${withDate} · ${n}`
}
