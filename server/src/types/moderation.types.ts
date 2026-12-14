export const REPORT_CONTENT_TYPES = ['review', 'note', 'ask-answer', 'user'] as const
export type ReportContentType = (typeof REPORT_CONTENT_TYPES)[number]

export const REPORT_REASONS = ['spam', 'offensive', 'harassment', 'false-info', 'other'] as const
export type ReportReason = (typeof REPORT_REASONS)[number]

export const REPORT_STATUSES = ['open', 'resolved', 'dismissed'] as const
export type ReportStatus = (typeof REPORT_STATUSES)[number]

/** What the reporter saw, so a moderator can judge content that lives on another service. */
export interface ReportContext {
  text?: string
  authorName?: string
  placeId?: string
  placeName?: string
  url?: string
}

export interface ContentReport {
  id: string
  reporterId: string | null
  reporterEmail: string | null
  contentType: ReportContentType
  contentId: string
  authorKey: string | null
  reason: ReportReason
  details: string | null
  context: ReportContext
  status: ReportStatus
  createdAt: Date
  resolvedAt: Date | null
}

export interface UserBlock {
  id: string
  authorKey: string
  label: string
  createdAt: Date
}
