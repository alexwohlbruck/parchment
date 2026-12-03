import { api } from '@/lib/api'
import type { StreetImageryPreview } from '@/types/place.types'

export async function fetchStreetImageryPreview(
  lat: number,
  lng: number,
  signal?: AbortSignal,
): Promise<StreetImageryPreview | null> {
  const { data } = await api.get<{ preview: StreetImageryPreview | null }>(
    '/places/street-imagery',
    { params: { lat, lng }, signal },
  )
  return data.preview
}
