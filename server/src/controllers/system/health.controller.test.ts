/**
 * The container healthcheck, the e2e harness and the web client's connectivity
 * probe all poll `GET /` anonymously, so it must stay cheap and public. The
 * dependency report behind it is for operators only.
 */

import { describe, test, expect, mock, beforeEach } from 'bun:test'
import { createTestApp, req } from '../../test/app'
import { authMockModule, resetAuth, setAuthUser, setHasPermission } from '../../test/auth-mock'
import type { DependencyHealth } from '../../lib/system/health-status'

mock.module('../../middleware/auth.middleware', () => authMockModule())

let dependencies: DependencyHealth = { database: 'healthy', geocoding: 'healthy', routing: 'healthy' }
const checkDependencies = mock(async () => dependencies)

mock.module('../../services/system/health.service', () => ({ checkDependencies }))

const healthCheck = (await import('./health.controller')).default
const app = createTestApp(healthCheck)

beforeEach(() => {
  resetAuth()
  dependencies = { database: 'healthy', geocoding: 'healthy', routing: 'healthy' }
  checkDependencies.mockClear()
})

describe('GET /', () => {
  test('answers anonymously with only the status and version', async () => {
    setAuthUser(null)

    const res = await req(app).get('/')

    expect(res.status).toBe(200)
    expect(Object.keys(res.body).sort()).toEqual(['status', 'version'])
    expect(res.body.version).toMatch(/^\d+\.\d+\.\d+/)
  })

  test('probes no dependencies', async () => {
    await req(app).get('/')

    expect(checkDependencies).not.toHaveBeenCalled()
  })
})

describe('GET /health', () => {
  test('is refused to signed-out callers and users without system:read', async () => {
    setHasPermission(false)
    expect((await req(app).get('/health')).status).toBe(403)

    setAuthUser(null)
    expect((await req(app).get('/health')).status).toBe(401)
    expect(checkDependencies).not.toHaveBeenCalled()
  })

  test('reports dependencies, uptime and memory to operators', async () => {
    const res = await req(app).get('/health')

    expect(res.status).toBe(200)
    expect(res.body.status).toBe('healthy')
    expect(res.body.services).toEqual(dependencies)
    expect(typeof res.body.uptime).toBe('number')
    expect(typeof res.body.memory.heapUsed).toBe('number')
  })

  test('207s when a dependency is degraded and 503s when one is down', async () => {
    dependencies = { ...dependencies, routing: 'degraded' }
    expect((await req(app).get('/health')).status).toBe(207)

    dependencies = { ...dependencies, database: 'unhealthy' }
    expect((await req(app).get('/health')).status).toBe(503)
  })
})
