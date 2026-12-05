import { afterEach, describe, expect, mock, spyOn, test } from 'bun:test'

mock.module('../integrations', () => ({
  integrationManager: {
    getConfiguredIntegrations: () => [{ integrationId: 'barrelman', config: { host: 'http://barrelman.test' } }],
  },
}))

const { fetchBikeshareStatus } = await import('./bikeshare-status.service')

afterEach(() => mock.restore())

describe('fetchBikeshareStatus', () => {
  test('bounds the Barrelman request with a timeout', async () => {
    delete process.env.BARRELMAN_HOST
    const fetchSpy = spyOn(globalThis, 'fetch').mockResolvedValue(new Response(null, { status: 404 }))

    await fetchBikeshareStatus({ systemId: 'citi', stationId: '1' })

    expect(String(fetchSpy.mock.calls[0]![0])).toStartWith('http://barrelman.test/gbfs/station?')
    expect(fetchSpy.mock.calls[0]![1]?.signal).toBeInstanceOf(AbortSignal)
  })
})
