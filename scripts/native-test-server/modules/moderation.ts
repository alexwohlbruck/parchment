import type { ContentReport, UserBlock } from '../../../server/src/types/moderation.types'
import type { Serialized } from '../../../server/src/types/wire.types'
import { del, get, post, type Route } from '../router'

const blocks: Serialized<UserBlock>[] = [
  { id: 'blk-1', authorKey: 'osm:4211', label: 'roadwork_rick', createdAt: '2026-11-02T14:00:00.000Z' },
]

const reports: Serialized<ContentReport>[] = [
  {
    id: 'rep-1',
    reporterId: 'user-2',
    reporterEmail: 'vespucci@parchment.test',
    contentType: 'review',
    contentId: 'mangrove-rev-88',
    authorKey: 'mangrove:CheapDeals',
    reason: 'spam',
    details: 'Same text on every coffee shop in town',
    context: { text: 'Best coffee! Visit cheap-deals.example for 50% off', authorName: 'CheapDeals', placeName: 'Undercurrent Coffee' },
    status: 'open',
    createdAt: '2026-12-12T16:20:00.000Z',
    resolvedAt: null,
  },
  {
    id: 'rep-2',
    reporterId: null,
    reporterEmail: null,
    contentType: 'note',
    contentId: '4512093',
    authorKey: 'osm:4211',
    reason: 'harassment',
    details: null,
    context: { text: 'The owner of this shop is a crook', authorName: 'roadwork_rick' },
    status: 'open',
    createdAt: '2026-12-11T09:05:00.000Z',
    resolvedAt: null,
  },
]

/** Account deletion answers like the real server, but only ever forgets this process's state. */
export const routes: Route[] = [
  post('/users/me/delete/step-up', () => ({ method: 'email' })),
  del('/users/me', ({ body }) =>
    body?.confirm === 'delete-my-account' && body?.code
      ? new Response(null, { status: 204 })
      : Response.json({ message: "Couldn't confirm it's you. Try again." }, { status: 401 })),

  post('/moderation/reports', () => Response.json({ id: crypto.randomUUID() }, { status: 201 })),
  get('/moderation/reports', ({ query }) => {
    const status = query.get('status')
    const data = status ? reports.filter((r) => r.status === status) : reports
    return { data, total: data.length, page: 1, limit: 50 }
  }),
  get('/moderation/blocks', () => ({ blocks })),
  post('/moderation/blocks', ({ body }) => {
    const block = { id: crypto.randomUUID(), authorKey: body.authorKey, label: body.label, createdAt: new Date().toISOString() }
    blocks.unshift(block)
    return { block }
  }),
  del('/moderation/blocks/:id', ({ params }) => {
    const index = blocks.findIndex((b) => b.id === params.id)
    if (index >= 0) blocks.splice(index, 1)
    return null
  }),
]
