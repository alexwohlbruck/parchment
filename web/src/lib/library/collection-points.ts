import type { Bookmark, DecryptedPoint, PublicBookmark } from '@/types/library.types'
import type { FrequentType } from '@/lib/library/frequents'

/** A private collection's point, shaped like a bookmark row for the shared list UI. */
export function pointAsBookmark(point: DecryptedPoint, ownerUserId: string): Bookmark {
  return {
    ...point,
    address: point.address ?? undefined,
    frequentType: (point.frequentType ?? undefined) as FrequentType | undefined,
    userId: ownerUserId,
    createdAt: point.createdAt ?? '',
    updatedAt: point.updatedAt ?? point.createdAt ?? '',
  }
}

/** A public collection's place, shaped like a bookmark row; the link never names its owner. */
export function publicPlaceAsBookmark(place: PublicBookmark): Bookmark {
  return { ...place, userId: '' }
}
