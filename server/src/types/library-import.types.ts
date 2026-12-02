/** A place read from another app's export, as much as that app gave us. */
export interface ImportCandidate {
  key: string
  name: string
  lat?: number
  lng?: number
  address?: string
  /** Google's customer id for the place, the decimal `cid` in its Maps links. */
  googleCid?: string
  /** An Apple Place ID. */
  appleId?: string
}

/**
 * matched: an OSM place at the spot the other app gave. located: that spot,
 * with nothing on OSM there. guessed: an OSM place with the same name near the
 * rest of the list, for an entry that came with no location at all.
 */
export type ImportStatus = 'matched' | 'located' | 'guessed' | 'missing'

export interface ImportedPlace {
  externalIds: Record<string, string>
  name: string
  address: string | null
  lat: number
  lng: number
  icon?: string
  iconPack?: 'lucide' | 'maki'
  category?: string
}

export interface ResolvedCandidate {
  key: string
  status: ImportStatus
  place: ImportedPlace | null
}
