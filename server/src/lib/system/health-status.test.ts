import { describe, expect, test } from 'bun:test'
import { overallStatus } from './health-status'

describe('overallStatus', () => {
  test('is the worst dependency status', () => {
    expect(overallStatus({ database: 'healthy', geocoding: 'healthy', routing: 'healthy' })).toBe('healthy')
    expect(overallStatus({ database: 'healthy', geocoding: 'degraded', routing: 'healthy' })).toBe('degraded')
    expect(overallStatus({ database: 'unhealthy', geocoding: 'degraded', routing: 'healthy' })).toBe('unhealthy')
  })
})
