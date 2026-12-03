import { api } from '@/lib/api'
import type { ImportCandidate, ResolvedCandidate } from '@/lib/library/import/import.types'
type LatLng = { lat: number; lng: number }

/** How many places the server resolves per request. */
export const RESOLVE_BATCH = 25
/** How many notes one request may leave. */
export const NOTE_BATCH = 20

export type ImportNoteOutcome = 'noted' | 'mapped' | 'already-noted' | 'no-account' | 'failed'

export async function resolveImportBatch(
  places: ImportCandidate[],
  near?: LatLng,
): Promise<ResolvedCandidate[]> {
  const { data } = await api.post<ResolvedCandidate[]>('/library/import/resolve', { places, near })
  return data
}

export async function readAppleGuide(url: string): Promise<{ name: string | null; places: ResolvedCandidate[] }> {
  const { data } = await api.post('/library/import/apple-guide', { url }, { timeout: 180_000, silentStatuses: [400] })
  return data
}

export async function noteImportedPlaces(
  places: { name: string; lat: number; lng: number }[],
): Promise<ImportNoteOutcome[]> {
  const { data } = await api.post<{ outcomes: ImportNoteOutcome[] }>('/library/import/notes', { places }, { timeout: 120_000 })
  return data.outcomes
}
