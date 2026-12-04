import { describe, test, expect, mock } from 'bun:test'
import { createDbMock } from '../../test/db-mock'

const dbMock = createDbMock()
mock.module('../../db', () => ({ db: dbMock.db }))

const { sweepDeviceTransfers } = await import('./device-transfer.service')

describe('sweepDeviceTransfers', () => {
  test('empties expired sessions and deletes rows past the rate window', async () => {
    await sweepDeviceTransfers()

    expect(dbMock.updated[0]).toEqual({ sealedSeed: null, senderSignature: null })
    expect(dbMock.deleteCount).toBe(1)
  })
})
