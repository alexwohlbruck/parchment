import { describe, expect, test } from 'bun:test'
import { envApiKey, envIntegrations } from './env-integrations'
import {
  IntegrationCapabilityId,
  IntegrationId,
} from '../../../types/integration.enums'
import type { IntegrationRecord } from '../../../schema/integrations.schema'

const capabilities = () => [IntegrationCapabilityId.SEARCH]
const env = { GOOGLE_MAPS_API_KEY: ' g-key ' }

describe('envIntegrations', () => {
  test('stands in for a Google Maps row from GOOGLE_MAPS_API_KEY', () => {
    const [record] = envIntegrations([], capabilities, env)
    expect(record).toMatchObject({
      id: 'env:google-maps',
      userId: null,
      integrationId: IntegrationId.GOOGLE_MAPS,
      scheme: 'server-key',
      config: { apiKey: 'g-key' },
      capabilities: [{ id: IntegrationCapabilityId.SEARCH, active: true }],
    })
  })

  test('a stored system row wins over the env key', () => {
    const stored = [
      { integrationId: IntegrationId.GOOGLE_MAPS } as IntegrationRecord,
    ]
    expect(envIntegrations(stored, capabilities, env)).toEqual([])
  })

  test('adds nothing without a key, or with a blank one', () => {
    expect(envIntegrations([], capabilities, {})).toEqual([])
    expect(envIntegrations([], capabilities, { GOOGLE_MAPS_API_KEY: '  ' })).toEqual([])
  })
})

describe('envApiKey', () => {
  test('reads only integrations that have an env key', () => {
    expect(envApiKey(IntegrationId.GOOGLE_MAPS, env)).toBe('g-key')
    expect(envApiKey(IntegrationId.ESRI, { ESRI_API_KEY: 'x' })).toBeUndefined()
  })
})
