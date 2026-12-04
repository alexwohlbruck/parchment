import { describe, expect, test } from 'bun:test'
import { availableIntegrations } from '../../services/integrations/core/integration-definitions'
import { IntegrationId } from '../../types/integration.enums'
import { extractPublicConfig } from './public-config'

const definition = (id: IntegrationId) => availableIntegrations.find((d) => d.id === id)

describe('extractPublicConfig', () => {
  test('keeps only the listed fields', () => {
    expect(
      extractPublicConfig({ accessToken: 'pk.public', secret: 'sk' }, definition(IntegrationId.MAPBOX)),
    ).toEqual({ accessToken: 'pk.public' })
  })

  test.each([IntegrationId.OPENWEATHERMAP, IntegrationId.OPENAQ, IntegrationId.FIRMS])(
    'keeps the %s key on the server, which makes every call with it',
    (id) => {
      expect(extractPublicConfig({ apiKey: 'server-only' }, definition(id))).toEqual({})
    },
  )
})
