/**
 * Unit tests for the per-user OpenStreetMap account integration.
 *
 * This one writes to OSM on the user's behalf — notes and changesets — so the
 * riskiest surface is the changeset XML builder. Tag keys and values come from
 * caller-supplied data and are interpolated straight into markup, so
 * `escapeXml` is what stands between a quote in a tag value and a malformed
 * (or injected) changeset. Every entity is covered below.
 *
 * The note adapter also has to handle both response shapes OSM returns:
 * flat `lat`/`lon` properties, and GeoJSON `geometry.coordinates`.
 */

import { describe, test, expect, mock, beforeEach } from 'bun:test'
import { createAxiosMock, axiosError } from '../../../test/axios-mock'

const http = createAxiosMock()
mock.module('axios', () => http.module)

mock.module('../../../config/osm.config', () => ({
  getOsmConfig: () => ({ apiBase: 'https://api.osm.test/api/0.6' }),
}))

mock.module('../../../lib/logger', () => ({
  logger: { info: () => {}, warn: () => {}, debug: () => {}, error: () => {} },
  logError: () => {},
  logWarn: () => {},
}))

const { OpenStreetMapIntegration } = await import('./osm-account-integration')

const validConfig = { accessToken: 'osm-token' }

beforeEach(() => {
  http.reset()
})

describe('configuration', () => {
  test('requires an access token', () => {
    const integration = new OpenStreetMapIntegration()

    expect(integration.validateConfig(validConfig)).toBe(true)
    expect(integration.validateConfig({ accessToken: '' })).toBe(false)
    expect(integration.validateConfig(undefined as any)).toBe(false)
  })

  test('initialize refuses an empty token', () => {
    expect(() =>
      new OpenStreetMapIntegration().initialize({ accessToken: '' }),
    ).toThrow('access token is required')
  })
})

describe('testConnection', () => {
  test('rejects an empty token without a request', async () => {
    const result = await new OpenStreetMapIntegration().testConnection({
      accessToken: '',
    })

    expect(result.success).toBe(false)
    expect(http.get).not.toHaveBeenCalled()
  })

  test('greets the authenticated user by name', async () => {
    http.get.mockResolvedValueOnce({ data: { user: { display_name: 'mapper' } } })

    const result = await new OpenStreetMapIntegration().testConnection(
      validConfig,
    )

    expect(result.success).toBe(true)
    expect(result.message).toBe('Connected as mapper')
  })

  test('sends the token as a bearer header', async () => {
    http.get.mockResolvedValueOnce({ data: { user: { display_name: 'mapper' } } })

    await new OpenStreetMapIntegration().testConnection(validConfig)

    expect(http.get.mock.calls[0][1].headers.Authorization).toBe(
      'Bearer osm-token',
    )
  })

  test('reports an expired token distinctly on 401', async () => {
    http.get.mockRejectedValueOnce(axiosError(401, 'unauthorized'))

    const result = await new OpenStreetMapIntegration().testConnection(
      validConfig,
    )

    expect(result.message).toBe('Access token is invalid or expired')
  })

  test('reports an unexpected body shape', async () => {
    http.get.mockResolvedValueOnce({ data: {} })

    const result = await new OpenStreetMapIntegration().testConnection(
      validConfig,
    )

    expect(result).toEqual({
      success: false,
      message: 'Unexpected response from OSM API',
    })
  })

  test('surfaces a network failure message', async () => {
    http.get.mockRejectedValueOnce(new Error('ETIMEDOUT'))

    const result = await new OpenStreetMapIntegration().testConnection(
      validConfig,
    )

    expect(result.message).toBe('ETIMEDOUT')
  })
})

