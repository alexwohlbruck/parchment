import { api } from '@/lib/api'
import type {
  ListingSummary,
  ProviderListing,
} from '@server/types/place-listing.types'
import { SOURCE } from '@/lib/place/sources'

export type { ListingSummary, ProviderListing }

export async function fetchPlaceListings(id: string): Promise<ProviderListing[]> {
  const { data } = await api.get<{ listings: ProviderListing[] }>('/places/listings', {
    params: { source: SOURCE.OSM, id },
  })
  return data.listings
}

export async function fetchListingCandidates(
  id: string,
  provider: string,
  q?: string,
): Promise<ListingSummary[]> {
  const { data } = await api.get<{ candidates: ListingSummary[] }>('/places/listings/candidates', {
    params: { source: SOURCE.OSM, id, provider, q: q || undefined },
  })
  return data.candidates
}

export async function correctListing(
  id: string,
  provider: string,
  providerPlaceId: string | null,
): Promise<void> {
  await api.put('/places/listings', { source: SOURCE.OSM, id, provider, providerPlaceId })
}
