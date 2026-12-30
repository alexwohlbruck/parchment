import { fetchWidget } from '@/services/place/place-widgets.service'
import { reverseGeocode } from '@/services/search/geocoding.service'
import { pickAreaName, uniqueAreaName } from '@/lib/offline/area-name'
import type { RelatedPlacesData } from '@/types/place.types'

const NAME_TIMEOUT_MS = 3000

function withinTimeout<T>(promise: Promise<T>): Promise<T | null> {
  const timeout = new Promise<null>(resolve => setTimeout(() => resolve(null), NAME_TIMEOUT_MS))
  return Promise.race([promise.catch(() => null), timeout])
}

/** Names a new offline area after what covers its centre, made unique among `taken`; `fallback` when nothing answers. */
export async function nameOfflineArea(
  center: { lat: number; lng: number },
  taken: string[],
  options: { fallback: string; locale: string; savedAt?: Date },
): Promise<string> {
  const [containers, reverse] = await Promise.all([
    withinTimeout(fetchWidget<RelatedPlacesData>('related_places', { strategy: 'parent', ...center })),
    withinTimeout(reverseGeocode({ ...center, limit: 1 })),
  ])
  const name = pickAreaName(containers?.data?.value?.parents ?? [], reverse?.results?.[0]?.address?.value) ?? options.fallback
  const dated = (options.savedAt ?? new Date()).toLocaleDateString(options.locale, { month: 'short', day: 'numeric' })
  return uniqueAreaName(name, taken, dated)
}
