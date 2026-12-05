import { describe, test, expect, mock, beforeEach } from 'bun:test'
import { createAxiosMock } from '../../test/axios-mock'
import { createDbMock } from '../../test/db-mock'

const http = createAxiosMock()
mock.module('axios', () => http.module)
const dbMock = createDbMock()
mock.module('../../db', () => ({ db: dbMock.db }))
const assertPublicUrl = mock(async (_url: string) => {})
mock.module('../../lib/outbound-fetch', () => ({ assertPublicUrl, outboundRequestConfig: {} }))
mock.module('../../lib/logger', () => ({ logger: { warn: () => {} } }))

const { clientFromMetadataUrl } = await import('./client-metadata.service')

let run = 0
const newClientId = () => `https://client.test/metadata-${++run}.json`
const documentFor = (clientId: string) => ({
  client_id: clientId,
  client_name: 'Desk app',
  redirect_uris: ['https://client.test/callback'],
})
const rowFor = (clientId: string) => ({ id: clientId, name: 'Desk app', redirectUris: ['https://client.test/callback'] })

beforeEach(() => {
  http.reset()
  dbMock.reset()
  assertPublicUrl.mockClear()
})

describe('clientFromMetadataUrl', () => {
  test('checks the host, fetches the document and stores it as the client', async () => {
    const clientId = newClientId()
    http.get.mockResolvedValueOnce({ data: documentFor(clientId) })
    dbMock.setReturningRows([rowFor(clientId)])

    expect(await clientFromMetadataUrl(clientId)).toEqual(rowFor(clientId) as any)
    expect(assertPublicUrl).toHaveBeenCalledWith(clientId)
    expect(dbMock.inserted).toEqual([
      { id: clientId, name: 'Desk app', redirectUris: ['https://client.test/callback'], clientUri: null },
    ])
  })

  test('reuses a fetched document instead of fetching on every request', async () => {
    const clientId = newClientId()
    http.get.mockResolvedValueOnce({ data: documentFor(clientId) })
    dbMock.setReturningRows([rowFor(clientId)])

    await clientFromMetadataUrl(clientId)
    await clientFromMetadataUrl(clientId)
    expect(http.get).toHaveBeenCalledTimes(1)
  })

  test('rejects a document describing another client, even with a stored copy', async () => {
    const clientId = newClientId()
    http.get.mockResolvedValueOnce({ data: documentFor('https://client.test/someone-else.json') })
    dbMock.setSelectRows([rowFor(clientId)])

    expect(await clientFromMetadataUrl(clientId)).toBeNull()
    expect(dbMock.insertCount).toBe(0)
  })

  test('falls back to the stored client while the host is unreachable', async () => {
    const clientId = newClientId()
    http.get.mockRejectedValueOnce(new Error('ECONNREFUSED'))
    dbMock.setSelectRows([rowFor(clientId)])

    expect(await clientFromMetadataUrl(clientId)).toEqual(rowFor(clientId) as any)
  })

  test('is unknown when the host is unreachable and nothing is stored', async () => {
    http.get.mockRejectedValueOnce(new Error('ECONNREFUSED'))
    expect(await clientFromMetadataUrl(newClientId())).toBeNull()
  })
})
