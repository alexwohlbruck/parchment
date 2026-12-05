import { describe, test, expect, mock, beforeEach } from 'bun:test'
import { createDbMock } from '../../test/db-mock'
import { IntegrationId } from '../../types/integration.enums'

const dbMock = createDbMock()
mock.module('../../db', () => ({ db: dbMock.db }))

const initializeIntegration = mock(async () => {})
mock.module('./index', () => ({ integrationManager: { initializeIntegration } }))

const { updateIntegration, IntegrationRequestError } = await import('./integrations.service')

const row = (userId: string | null) => ({
  id: 'row-1',
  userId,
  integrationId: IntegrationId.DAWARICH,
  scheme: 'user-e2ee',
  configCiphertext: null,
  configNonce: null,
  configKeyVersion: 1,
  capabilities: '[]',
  createdAt: new Date(),
  updatedAt: new Date(),
})

const capabilities = { capabilities: [] }

beforeEach(() => {
  dbMock.reset()
  initializeIntegration.mockClear()
})

describe('updateIntegration', () => {
  test('refuses a system row when updating for a user', async () => {
    // The user-scoped lookup finds nothing; anything after it would be the system row.
    dbMock.queueSelect([])
    dbMock.setSelectRows([row(null)])

    await expect(updateIntegration('row-1', 'user-1', capabilities)).rejects.toBeInstanceOf(
      IntegrationRequestError,
    )
    expect(dbMock.updateCount).toBe(0)
    expect(initializeIntegration).not.toHaveBeenCalled()
  })

  test('updates the caller’s own row', async () => {
    dbMock.setSelectRows([row('user-1')])

    const updated = await updateIntegration('row-1', 'user-1', capabilities)

    expect(updated.userId).toBe('user-1')
    expect(dbMock.updateCount).toBe(1)
  })

  test('updates a system row when no user is given', async () => {
    dbMock.setSelectRows([row(null)])

    const updated = await updateIntegration('row-1', undefined, capabilities)

    expect(updated.userId).toBeNull()
    expect(dbMock.updateCount).toBe(1)
  })
})
