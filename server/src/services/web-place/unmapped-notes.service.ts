import { getOsmConfig } from '../../config/osm.config'
import { normalizeName } from '../../lib/web-place/name-match'
import type { LatLng } from '../../types/ask.types'
import { openOsmNoteTexts, osmAccountToken, postOsmNote } from '../osm/osm-account.service'
import { mappedNamesake } from './web-place.service'

/** About 50 m either side, to find a note someone already left about the place. */
const NOTE_SEARCH_DEG = 0.0005

export type UnmappedNoteOutcome = 'noted' | 'mapped' | 'already-noted' | 'no-account'

/** Development servers only post to the OSM sandbox, never to the real map. */
export function maySendNotes(): boolean {
  return process.env.NODE_ENV === 'production' || getOsmConfig().server !== 'production'
}

/** Leaves an OSM note asking mappers to add a place, unless it's mapped or someone already asked. */
export async function noteUnmappedPlace(params: {
  name: string
  center: LatLng
  text: string
  userId: string
}): Promise<{ outcome: UnmappedNoteOutcome; noteId?: number }> {
  const { name, center, text, userId } = params
  if (await mappedNamesake(name, center, { near: center })) return { outcome: 'mapped' }
  if (await openNoteNames(name, center)) return { outcome: 'already-noted' }
  const token = await osmAccountToken(userId)
  if (!token) return { outcome: 'no-account' }
  const note = await postOsmNote(token, center.lat, center.lng, text)
  return { outcome: 'noted', noteId: note?.properties?.id }
}

/** True when an open note near the place already names it. */
async function openNoteNames(name: string, { lat, lng }: LatLng): Promise<boolean> {
  const bbox = [lng - NOTE_SEARCH_DEG, lat - NOTE_SEARCH_DEG, lng + NOTE_SEARCH_DEG, lat + NOTE_SEARCH_DEG].join(',')
  const wanted = ` ${normalizeName(name)} `
  return (await openOsmNoteTexts(bbox)).some((text) => ` ${normalizeName(text)} `.includes(wanted))
}
