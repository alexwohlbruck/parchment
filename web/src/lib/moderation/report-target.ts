import { noteAuthorKey, parchmentAuthorKey, reviewAuthorKey } from '@server/lib/moderation/author-key'
import type { AttributedValue, Review } from '@/types/place.types'
import type { OsmNote } from '@server/types/osm-note.types'
import type { ReportContentType, ReportContext, ReportReason } from '@/types/moderation.types'

/** Something a user can report, and block the author of when it has one. */
export interface ReportTarget {
  contentType: ReportContentType
  contentId: string
  authorKey?: string
  authorName?: string
  context: ReportContext
}

/** The i18n key under `moderation.reasons` for each reason. */
export const REASON_LABEL_KEYS: Record<ReportReason, string> = {
  spam: 'spam',
  offensive: 'offensive',
  harassment: 'harassment',
  'false-info': 'falseInfo',
  other: 'other',
}

export const REPORT_TYPE_LABEL_KEYS: Record<ReportContentType, string> = {
  review: 'review',
  note: 'note',
  'ask-answer': 'askAnswer',
  user: 'user',
}

export function reviewTarget(
  review: AttributedValue<Review>,
  place: { id?: string; name?: AttributedValue<string | null> },
): ReportTarget {
  return {
    contentType: 'review',
    contentId: `${review.sourceId}:${review.value.id}`,
    authorKey: reviewAuthorKey(review) ?? undefined,
    authorName: review.value.authorName,
    context: {
      text: review.value.text.slice(0, 2000),
      authorName: review.value.authorName,
      placeId: place.id,
      placeName: place.name?.value ?? undefined,
      url: review.value.url,
    },
  }
}

export function noteTarget(note: OsmNote): ReportTarget {
  const opening = note.comments[0]
  return {
    contentType: 'note',
    contentId: String(note.id),
    authorKey: noteAuthorKey(note) ?? undefined,
    authorName: opening?.user,
    context: { text: opening?.text?.slice(0, 2000), authorName: opening?.user },
  }
}

export function askAnswerTarget(answerId: string, text: string, question?: string): ReportTarget {
  return {
    contentType: 'ask-answer',
    contentId: answerId,
    context: { text: (question ? `Q: ${question}\n\nA: ${text}` : text).slice(0, 2000) },
  }
}

/** A Parchment user, reported or blocked by handle. */
export function userTarget(handle: string): ReportTarget {
  return {
    contentType: 'user',
    contentId: handle,
    authorKey: parchmentAuthorKey(handle),
    authorName: handle,
    context: { authorName: handle },
  }
}
