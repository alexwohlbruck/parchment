import { t } from 'elysia'
import { inSync, literals, nullable, timestamp, type InSync } from '../api-docs.schemas'
import {
  REPORT_CONTENT_TYPES,
  REPORT_REASONS,
  REPORT_STATUSES,
  type ContentReport,
  type UserBlock,
} from '../../types/moderation.types'

export const reportContextSchema = t.Object(
  {
    text: t.Optional(t.String({ maxLength: 2000, description: 'The reported text as the reporter saw it' })),
    authorName: t.Optional(t.String({ maxLength: 200 })),
    placeId: t.Optional(t.String({ maxLength: 300 })),
    placeName: t.Optional(t.String({ maxLength: 300 })),
    url: t.Optional(t.String({ maxLength: 1000 })),
  },
  { additionalProperties: false },
)

export const newReportSchema = t.Object({
  contentType: literals(REPORT_CONTENT_TYPES),
  contentId: t.String({ minLength: 1, maxLength: 300, description: 'Review id, OSM note id, Ask message id or handle' }),
  authorKey: t.Optional(t.String({ maxLength: 300, description: 'Who wrote it, e.g. `osm:123` or `mangrove:Sam`' })),
  reason: literals(REPORT_REASONS),
  details: t.Optional(t.String({ maxLength: 500 })),
  context: t.Optional(reportContextSchema),
})

export const reportSchema = t.Object({
  id: t.String(),
  reporterId: nullable(t.String({ description: 'Null once the reporter has deleted their account' })),
  reporterEmail: nullable(t.String()),
  contentType: literals(REPORT_CONTENT_TYPES),
  contentId: t.String(),
  authorKey: nullable(t.String()),
  reason: literals(REPORT_REASONS),
  details: nullable(t.String()),
  context: reportContextSchema,
  status: literals(REPORT_STATUSES),
  createdAt: timestamp(),
  resolvedAt: nullable(timestamp()),
})
inSync<InSync<typeof reportSchema, ContentReport>>()

export const reportPageSchema = t.Object({
  data: t.Array(reportSchema),
  total: t.Number(),
  page: t.Number(),
  limit: t.Number(),
})

export const blockSchema = t.Object({
  id: t.String(),
  authorKey: t.String(),
  label: t.String(),
  createdAt: timestamp(),
})
inSync<InSync<typeof blockSchema, UserBlock>>()

export { jsonResponse } from '../../types/api-response.types'
