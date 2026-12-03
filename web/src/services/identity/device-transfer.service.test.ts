import { beforeEach, describe, expect, test, vi } from 'vitest'
import type { SealedTransferPayload } from '@/lib/identity/device-transfer'
import { api } from '@/lib/api'
import {
  cancelTransferSession,
  createTransferSession,
  fetchTransferSession,
  uploadTransferPayload,
} from './device-transfer.service'

vi.mock('@/lib/api', () => ({
  api: { get: vi.fn(), post: vi.fn(), delete: vi.fn() },
}))

beforeEach(() => vi.clearAllMocks())

describe('device transfer requests', () => {
  test('creates a session from the receiver key', async () => {
    const session = { sessionId: 's1', expiresAt: 'later' }
    vi.mocked(api.post).mockResolvedValueOnce({ data: session })
    expect(await createTransferSession('pub')).toEqual(session)
    expect(api.post).toHaveBeenCalledWith('/device-transfer', {
      receiverEphemeralPub: 'pub',
    })
  })

  test('polls a session without surfacing not-ready statuses', async () => {
    const session = { sessionId: 's1', sealedSeed: null }
    vi.mocked(api.get).mockResolvedValueOnce({ data: session })
    expect(await fetchTransferSession('s1')).toEqual(session)
    expect(api.get).toHaveBeenCalledWith('/device-transfer/s1', {
      silentStatuses: [404, 425],
    })
  })

  test('uploads the sealed payload and cancels by session id', async () => {
    const payload = { sealedSeed: 'x' } as unknown as SealedTransferPayload
    await uploadTransferPayload('s1', payload)
    expect(api.post).toHaveBeenCalledWith('/device-transfer/s1/upload', payload)
    await cancelTransferSession('s1')
    expect(api.delete).toHaveBeenCalledWith('/device-transfer/s1')
  })
})
