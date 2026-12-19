import { beforeEach, describe, expect, mock, test } from 'bun:test'
import { authMockModule, resetAuth, setAuthUser, setPermissions, TEST_USER } from '../../test/auth-mock'
import { createTestApp, req } from '../../test/app'
import { PermissionId } from '../../types/auth.types'

const createReport = mock(async (_userId: string, _report: unknown) => ({ id: 'rep-1' }))
const listReports = mock(async (_query: unknown) => ({ data: [], total: 0, page: 1, limit: 50 }))
const setReportStatus = mock(async (_id: string, _status: string, _by: string) => true)
const listBlocks = mock(async (_userId: string) => [])
const addBlock = mock(async (_userId: string, authorKey: string, label: string) => ({
  id: 'blk-1',
  authorKey,
  label,
  createdAt: new Date('2026-12-01T00:00:00Z'),
}))
const removeBlock = mock(async (_userId: string, _id: string) => true)
const reportedContentKeys = mock(async (_userId: string) => new Set(['review:mangrove:r1']))

mock.module('../../services/moderation/moderation.service', () => ({
  createReport,
  listReports,
  setReportStatus,
  listBlocks,
  addBlock,
  removeBlock,
  reportedContentKeys,
}))
mock.module('../../services/user/user.service', () => ({
  getUserHandle: async () => 'me@parchment.test',
}))
mock.module('../../middleware/auth.middleware', () => authMockModule())

const moderation = (await import('./moderation.controller')).default
const app = createTestApp(moderation)

beforeEach(() => {
  resetAuth()
  for (const fn of [createReport, listReports, setReportStatus, addBlock, removeBlock]) fn.mockClear()
})

describe('reports', () => {
  test('any signed-in user can file one', async () => {
    const body = {
      contentType: 'note',
      contentId: '4242',
      authorKey: 'osm:7',
      reason: 'harassment',
      context: { text: 'Rude note' },
    }
    const res = await req(app).post('/moderation/reports', { body })

    expect(res.status).toBe(201)
    expect(createReport).toHaveBeenCalledWith(TEST_USER.id, body)
  })

  test('rejects an unknown reason or content type', async () => {
    const res = await req(app).post('/moderation/reports', {
      body: { contentType: 'photo', contentId: '1', reason: 'meh' },
    })

    expect(res.status).toBe(422)
    expect(createReport).not.toHaveBeenCalled()
  })

  test('only moderators can list or resolve them', async () => {
    setPermissions([])
    expect((await req(app).get('/moderation/reports')).status).toBe(403)
    expect((await req(app).patch('/moderation/reports/rep-1', { body: { status: 'resolved' } })).status).toBe(403)

    setPermissions([PermissionId.MODERATION_MANAGE])
    expect((await req(app).get('/moderation/reports', { query: { status: 'open' } })).status).toBe(200)
    expect((await req(app).patch('/moderation/reports/rep-1', { body: { status: 'resolved' } })).status).toBe(204)
    expect(setReportStatus).toHaveBeenCalledWith('rep-1', 'resolved', TEST_USER.id)
  })

  test('require a session', async () => {
    setAuthUser(null)
    expect((await req(app).post('/moderation/reports', { body: {} })).status).toBe(401)
  })
})

describe('blocks', () => {
  test('list includes what the caller reported', async () => {
    const res = await req(app).get('/moderation/blocks')
    expect(res.status).toBe(200)
    expect(res.body).toEqual({ blocks: [], reported: ['review:mangrove:r1'] })
  })

  test('block an author by key', async () => {
    const res = await req(app).post('/moderation/blocks', { body: { authorKey: 'osm:7', label: 'mapper' } })

    expect(res.status).toBe(200)
    expect(addBlock).toHaveBeenCalledWith(TEST_USER.id, 'osm:7', 'mapper')
  })

  test("can't block yourself", async () => {
    const res = await req(app).post('/moderation/blocks', {
      body: { authorKey: 'parchment:me@parchment.test', label: 'me' },
    })

    expect(res.status).toBe(400)
    expect(addBlock).not.toHaveBeenCalled()
  })

  test('rejects a key without a namespace', async () => {
    const res = await req(app).post('/moderation/blocks', { body: { authorKey: 'Sam', label: 'Sam' } })
    expect(res.status).toBe(422)
  })

  test('unblocking someone not blocked is a 404', async () => {
    removeBlock.mockImplementationOnce(async () => false)
    expect((await req(app).delete('/moderation/blocks/nope')).status).toBe(404)
  })
})
