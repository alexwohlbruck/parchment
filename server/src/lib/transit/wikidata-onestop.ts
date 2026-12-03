const WIKIDATA_TRANSITLAND_ONESTOP_ID_PROPERTY = 'P11109'

export function extractAllOnestopIdsFromWikidata(wikidataEntity: any): string[] {
  if (!wikidataEntity?.claims) return []

  const onestopIdClaims = wikidataEntity.claims[WIKIDATA_TRANSITLAND_ONESTOP_ID_PROPERTY]
  if (!onestopIdClaims?.length) return []

  const onestopIds: string[] = []
  for (const claim of onestopIdClaims) {
    const onestopId = claim?.mainsnak?.datavalue?.value
    if (typeof onestopId === 'string') {
      onestopIds.push(onestopId)
    }
  }

  return onestopIds
}
