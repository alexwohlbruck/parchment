import Elysia, { t } from 'elysia'
import { permissions, requireAuth } from '../../middleware/auth.middleware'
import { i18nPlugin } from '../../middleware/i18n.middleware'
import { byUser, rateLimitHandler } from '../../middleware/rate-limit.middleware'
import { PermissionId } from '../../types/auth.types'
import { NO_CONTENT } from '../../types/api-response.types'
import { REPORT_STATUSES } from '../../types/moderation.types'
import { literals } from '../api-docs.schemas'
import { getUserHandle } from '../../services/user/user.service'
import { parchmentAuthorKey } from '../../lib/moderation/author-key'
import {
  addBlock,
  createReport,
  listBlocks,
  listReports,
  removeBlock,
  reportedContentKeys,
  setReportStatus,
} from '../../services/moderation/moderation.service'
import {
  blockSchema,
  jsonResponse,
  newReportSchema,
  reportPageSchema,
} from './moderation.schemas'

const app = new Elysia({ prefix: '/moderation' }).use(i18nPlugin)

const member = new Elysia().use(requireAuth)
const moderator = new Elysia().use(permissions(PermissionId.MODERATION_MANAGE))

const reportRateLimit = rateLimitHandler({ name: 'content-report', limit: 30, windowMs: 60 * 60_000 }, byUser)

member.post(
  '/reports',
  async ({ user, body, status }) => status(201, await createReport(user.id, body)),
  {
    beforeHandle: reportRateLimit,
    body: newReportSchema,
    detail: {
      tags: ['Moderation'],
      summary: 'Report content',
      description:
        'Flag a review, map note, Ask answer or user for a moderator. `context` carries what the reporter saw, ' +
        'since most reported content lives on another service. The reported review, note or user is hidden from ' +
        'the reporter from then on, and the server\'s admins get one email linking to Reports. 30 reports a user an hour.',
      responses: { 201: jsonResponse(t.Object({ id: t.String() }), 'The report was filed') },
    },
  },
)

member.get(
  '/blocks',
  async ({ user }) => {
    const [blocks, reported] = await Promise.all([listBlocks(user.id), reportedContentKeys(user.id)])
    return { blocks, reported: [...reported] }
  },
  {
    detail: {
      tags: ['Moderation'],
      summary: "List the caller's blocks",
      description: 'Also lists what the caller has reported, so clients can keep it hidden.',
      responses: {
        200: jsonResponse(
          t.Object({
            blocks: t.Array(blockSchema),
            reported: t.Array(t.String(), { description: 'Reported content as `<contentType>:<contentId>`' }),
          }),
          'Blocked authors, newest first, and reported content',
        ),
      },
    },
  },
)

member.post(
  '/blocks',
  async ({ user, body, status, t }) => {
    const own = await getUserHandle(user.id)
    if (own && body.authorKey === parchmentAuthorKey(own)) {
      return status(400, { message: t('errors.moderation.cannotBlockSelf') })
    }
    return { block: await addBlock(user.id, body.authorKey, body.label) }
  },
  {
    body: t.Object({
      authorKey: t.String({
        minLength: 3,
        maxLength: 300,
        pattern: '^[a-z0-9-]+:.+$',
        description: '`parchment:<handle>`, `osm:<uid>` or `<review source>:<author name>`',
      }),
      label: t.String({ minLength: 1, maxLength: 200, description: 'Name to show in the block list' }),
    }),
    detail: {
      tags: ['Moderation'],
      summary: 'Block an author',
      description:
        "Hides the author's content from the caller: reviews in place details, notes and comments in `GET /notes`, " +
        'and friend invitations, shares and shared collections from a blocked Parchment user. Blocking the same author again renames the entry.',
      responses: { 200: jsonResponse(t.Object({ block: blockSchema }), 'The block') },
    },
  },
)

member.delete(
  '/blocks/:id',
  async ({ user, params, status, t }) =>
    (await removeBlock(user.id, params.id))
      ? status(204)
      : status(404, { message: t('errors.moderation.blockNotFound') }),
  {
    params: t.Object({ id: t.String() }),
    detail: { tags: ['Moderation'], summary: 'Unblock an author', responses: { 204: NO_CONTENT } },
  },
)

moderator.get('/reports', async ({ query }) => listReports(query), {
  query: t.Object({
    status: t.Optional(literals(REPORT_STATUSES)),
    page: t.Optional(t.Numeric({ minimum: 1 })),
    limit: t.Optional(t.Numeric({ minimum: 1, maximum: 100 })),
  }),
  detail: {
    tags: ['Moderation'],
    summary: 'List reports',
    description: 'Moderators only. Newest first.',
    responses: { 200: jsonResponse(reportPageSchema, 'A page of reports') },
  },
})

moderator.patch(
  '/reports/:id',
  async ({ user, params, body, status, t }) =>
    (await setReportStatus(params.id, body.status, user.id))
      ? status(204)
      : status(404, { message: t('errors.moderation.reportNotFound') }),
  {
    params: t.Object({ id: t.String() }),
    body: t.Object({ status: literals(REPORT_STATUSES) }),
    detail: {
      tags: ['Moderation'],
      summary: 'Resolve or dismiss a report',
      description: 'Moderators only. Setting `open` reopens it.',
      responses: { 204: NO_CONTENT },
    },
  },
)

export default app.use(member).use(moderator)
