import type { AttributedValue, Review } from '../../types/place.types'
import type { OsmNote } from '../../types/osm-note.types'

/**
 * Identifies whoever wrote a piece of content, across the services it comes
 * from: `parchment:<handle>`, `osm:<uid>`, or `<source>:<author name>` for
 * reviews. Blocks and reports are keyed by it.
 */
export type AuthorKey = string

export const parchmentAuthorKey = (handle: string): AuthorKey => `parchment:${handle.toLowerCase()}`

export const osmAuthorKey = (uid: number | string): AuthorKey => `osm:${uid}`

export function reviewAuthorKey(review: AttributedValue<Review>): AuthorKey | null {
  const name = review.value.authorName?.trim()
  return name ? `${review.sourceId}:${name}` : null
}

export function noteAuthorKey(note: Pick<OsmNote, 'comments'>): AuthorKey | null {
  const uid = note.comments[0]?.uid
  return uid == null ? null : osmAuthorKey(uid)
}

export function withoutBlockedReviews<T extends { reviews?: AttributedValue<Review>[] }>(
  place: T,
  blocked: ReadonlySet<AuthorKey>,
): T {
  if (!blocked.size || !place.reviews?.length) return place
  const reviews = place.reviews.filter((review) => {
    const key = reviewAuthorKey(review)
    return !key || !blocked.has(key)
  })
  return reviews.length === place.reviews.length ? place : { ...place, reviews }
}

/** Drops notes a blocked author opened, and blocked authors' comments on the rest. */
export function withoutBlockedNotes(notes: OsmNote[], blocked: ReadonlySet<AuthorKey>): OsmNote[] {
  if (!blocked.size) return notes
  const isBlocked = (uid: number | undefined) => uid != null && blocked.has(osmAuthorKey(uid))
  return notes
    .filter((note) => !isBlocked(note.comments[0]?.uid))
    .map((note) => ({ ...note, comments: note.comments.filter((c) => !isBlocked(c.uid)) }))
}
