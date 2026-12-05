import { describe, test, expect, mock, beforeEach, setSystemTime, afterEach } from 'bun:test'
import { createDbMock } from '../../test/db-mock'

const dbMock = createDbMock()
mock.module('../../db', () => ({ db: dbMock.db }))

let integrationsByCapability: Record<string, unknown[]> = {}
let probeSucceeds = true
let probeThrows = false

const getConfiguredIntegrationsByCapability = mock(
  (capability: string) => integrationsByCapability[capability] ?? [],
)
const testIntegration = mock(async () => {
  if (probeThrows) throw new Error('probe exploded')
  return { success: probeSucceeds }
})

mock.module('../integrations', () => ({
  integrationManager: { getConfiguredIntegrationsByCapability, testIntegration },
}))

const { checkDependencies } = await import('./health.service')

let now = Date.parse('2026-12-04T12:00:00Z')
/** Step past the probe cache so each test sees fresh probes. */
function nextWindow() {
  now += 60_000
  setSystemTime(new Date(now))
}

const workingSelect = dbMock.db.select

beforeEach(() => {
  nextWindow()
  dbMock.reset()
  dbMock.db.select = workingSelect
  integrationsByCapability = {
    geocoding: [{ integrationId: 'pelias', config: {} }],
    routing: [{ integrationId: 'valhalla', config: {} }],
  }
  probeSucceeds = true
  probeThrows = false
  testIntegration.mockClear()
})

afterEach(() => setSystemTime())

describe('checkDependencies', () => {
  test('reports every dependency healthy when the probes succeed', async () => {
    expect(await checkDependencies()).toEqual({ database: 'healthy', geocoding: 'healthy', routing: 'healthy' })
  })

  test('a database failure is unhealthy', async () => {
    dbMock.db.select = () => {
      throw new Error('connection refused')
    }

    expect((await checkDependencies()).database).toBe('unhealthy')
  })

  test('a missing, failing or throwing provider is degraded, not fatal', async () => {
    integrationsByCapability.geocoding = []
    expect((await checkDependencies()).geocoding).toBe('degraded')

    nextWindow()
    probeSucceeds = false
    expect((await checkDependencies()).routing).toBe('degraded')

    nextWindow()
    probeThrows = true
    expect((await checkDependencies()).routing).toBe('degraded')
  })

  test('probes upstream providers at most once per 30 seconds', async () => {
    await checkDependencies()
    await checkDependencies()
    expect(testIntegration).toHaveBeenCalledTimes(2)

    setSystemTime(new Date(now + 31_000))
    await checkDependencies()
    expect(testIntegration).toHaveBeenCalledTimes(4)
  })
})
