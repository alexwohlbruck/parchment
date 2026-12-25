import type { IntegrationRecord } from '../../../schema/integrations.schema'
import {
  IntegrationCapabilityId,
  IntegrationId,
} from '../../../types/integration.enums'

/** System integrations a server can configure from its environment instead of the admin UI. */
const ENV_API_KEYS: Partial<Record<IntegrationId, string>> = {
  [IntegrationId.GOOGLE_MAPS]: 'GOOGLE_MAPS_API_KEY',
}

export const envIntegrationId = (integrationId: IntegrationId) =>
  `env:${integrationId}`

export function envApiKey(
  integrationId: IntegrationId,
  env: Record<string, string | undefined> = process.env,
): string | undefined {
  const name = ENV_API_KEYS[integrationId]
  return (name && env[name]?.trim()) || undefined
}

/** One record per env key whose integration has no stored system row; a stored row always wins. */
export function envIntegrations(
  stored: IntegrationRecord[],
  capabilitiesOf: (id: IntegrationId) => IntegrationCapabilityId[],
  env: Record<string, string | undefined> = process.env,
): IntegrationRecord[] {
  const storedIds = new Set(stored.map((r) => r.integrationId))
  const epoch = new Date(0)
  return (Object.keys(ENV_API_KEYS) as IntegrationId[]).flatMap(
    (integrationId) => {
      const apiKey = envApiKey(integrationId, env)
      if (!apiKey || storedIds.has(integrationId)) return []
      return [
        {
          id: envIntegrationId(integrationId),
          userId: null,
          integrationId,
          scheme: 'server-key' as const,
          capabilities: capabilitiesOf(integrationId).map((id) => ({
            id,
            active: true,
          })),
          config: { apiKey },
          createdAt: epoch,
          updatedAt: epoch,
        },
      ]
    },
  )
}
