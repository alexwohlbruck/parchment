import type { Place, RelatedParent } from '@/types/place.types'

/** Enough of a place to draw a related parent as a row. */
export function parentToPlace(parent: RelatedParent): Place {
  return {
    id: parent.id,
    name: parent.name
      ? { value: parent.name, sourceId: '', timestamp: '' }
      : null,
    placeType: parent.placeType
      ? { value: parent.placeType, sourceId: '', timestamp: '' }
      : null,
    icon: parent.icon ?? null,
  } as unknown as Place
}
