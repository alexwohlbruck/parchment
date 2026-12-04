import type {
  AttributedValue,
  PlacePhoto,
  Review,
  SourceReference,
} from '../../../types/place.types'
import { SOURCE } from '../../../constants/sources'
import { mangroveSubject, mangroveSubjectUrl, type ReviewSubject } from '../../../lib/place/mangrove'

/** The `reviews` block barrelman returns with a place, imported from Mangrove's dump. */
export interface BarrelmanReviews {
  /** Mean of the rated reviews, 0–100. */
  rating: number | null
  count: number
  ratedCount: number
  items: Array<{
    id: string
    source: string
    rating: number | null
    text: string | null
    author: string | null
    language: string | null
    license: string
    images: Array<{ src: string; label: string | null }>
    createdAt: string
    updatedAt: string
  }>
}

export interface AdaptedReviews {
  reviews: AttributedValue<Review>[]
  ratings?: {
    rating: AttributedValue<number>
    reviewCount: AttributedValue<number>
  }
  photos: AttributedValue<PlacePhoto>[]
  source: SourceReference
}

export function adaptMangroveReviews(
  block: BarrelmanReviews | null | undefined,
  subject: ReviewSubject | null,
): AdaptedReviews | null {
  if (!block?.count) return null
  const timestamp = new Date().toISOString()
  const attr = <T>(value: T): AttributedValue<T> => ({
    value,
    sourceId: SOURCE.MANGROVE,
    timestamp,
  })

  const reviews = block.items.flatMap((item) =>
    item.text
      ? [
          attr<Review>({
            id: item.id,
            text: item.text,
            rating: item.rating == null ? undefined : item.rating / 100,
            authorName: item.author ?? undefined,
            createdAt: item.createdAt,
            language: item.language ?? undefined,
          }),
        ]
      : [],
  )

  const photos = block.items.flatMap((item) =>
    item.images.map((image) =>
      attr<PlacePhoto>({
        url: image.src,
        sourceId: SOURCE.MANGROVE,
        alt: image.label ?? undefined,
        metadata: {
          license: item.license,
          ...(item.author ? { author: item.author } : {}),
        },
      }),
    ),
  )

  return {
    reviews,
    ratings:
      block.rating == null
        ? undefined
        : {
            rating: attr(Number((block.rating / 100).toFixed(2))),
            reviewCount: attr(block.ratedCount),
          },
    photos,
    source: {
      id: SOURCE.MANGROVE,
      name: 'Mangrove',
      ...(subject ? { url: mangroveSubjectUrl(mangroveSubject(subject)) } : {}),
    },
  }
}
