import { api } from '@/lib/api'
import type { StayOffers } from '@/types/integrations.types'
import type { BookingVenues } from '@server/types/place-listing.types'
import { SOURCE } from '@/lib/place/sources'

export interface StayOffersQuery {
  id: string
  checkin: string
  checkout: string
  adults: number
  currency: string
  nationality: string
}

export async function fetchBookingVenues(id: string, signal: AbortSignal): Promise<BookingVenues> {
  const { data } = await api.get<BookingVenues>('/places/booking-venues', { params: { source: SOURCE.OSM, id }, signal })
  return data
}

export async function fetchStayOffers({ id, ...stay }: StayOffersQuery, signal: AbortSignal): Promise<StayOffers | null> {
  const { data } = await api.get<{ offers: StayOffers | null }>('/places/stay-offers', {
    params: { source: SOURCE.OSM, id, ...stay },
    signal,
    timeout: 30_000,
  })
  return data.offers
}
